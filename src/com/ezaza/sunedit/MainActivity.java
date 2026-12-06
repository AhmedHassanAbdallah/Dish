package com.ezaza.sunedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int REQ_OPEN = 1, REQ_SAVE = 2, REQ_IMPORT = 3, REQ_MATCH = 4, REQ_INSPECT = 5, REQ_GX_SAVE = 6, REQ_LIBRARY_EXPORT = 8, REQ_REPORT_ATTACHMENTS = 12, REQ_FW_SAVE = 20, REQ_CONV_PICK = 21, REQ_CONV_SAVE = 22, REQ_MERGE_PICK = 23, REQ_MERGE_SAVE = 24;
    byte[] convPending; String convReport; String convLabel = "sunplus";
    byte[] mergePending; String mergeReport = ""; String mergeName = ""; String mergeExt = "bin"; int mergeFmt = 0;
    static final String VODAFONE_PACKAGE = "com.emeint.android.myservices";
    static final String INSTAPAY_PACKAGE = "com.egyptianbanks.instapay";

    interface Act { boolean run(); }
    interface Pred { boolean t(byte[] c); }
    interface OnPick { void on(int i); }

    Db db;
    GxNames gxWork;
    String gxFileName="gx.sdx";
    String fileName = "db.bin";
    int mode = 0; // 0 TV, 1 radio, 2 transponders
    int satFilter = -1;
    String query = "";
    int fScr = 0, fHd = 0, fFav = -1;
    boolean dirty = false;
    boolean actionsOpen = true;
    int maxLen = 32;
    Set<byte[]> sel = Collections.newSetFromMap(new IdentityHashMap<byte[], Boolean>());
    ArrayList<Object[]> undo = new ArrayList<>();
    List<byte[]> shown = new ArrayList<>();
    Map<byte[], Integer> pos = new IdentityHashMap<>();
    List<Tools.Cat> cats = Tools.defaultCats();
    Library.Entry pendingLibraryExport;
    ArrayList<Uri> reportAttachments = new ArrayList<>();
    TextView reportAttachmentStatus;

    FrameLayout root;
    TextView title;
    ListView list;
    BaseAdapter adapter;
    EditText search;
    TextView[] modeBtns = new TextView[3];
    TextView satBtn, filterBtn, selInfo;
    CheckBox hdrCb;
    LinearLayout selBar, statsBox, actionsBox;
    TextView fab;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTheme(Theme.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        RemoteConfig.load(this);
        Theme.apply(this);
        Starters.load(this);
        Learned.init(this);
        LauncherIcon.sync(this);
        maxLen = getSharedPreferences("s", 0).getInt("maxLen", 32);
        root = new FrameLayout(this);
        Theme.applyBackground(root);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        setContentView(root);
        Theme.applyWindow(this);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, new OnBackInvokedCallback() {
                @Override public void onBackInvoked() { leaveMainScreen(); }
            });
        }
        showHome();
        checkUpdatesOnLaunch();
    }

    /** Set when the manifest says this version is too old; onResume re-shows the blocking screen until he updates. */
    String forceUrl = null;
    String forceNotes = "";
    int latestVersion = 0;
    AlertDialog forceDialog = null;

    /** Silent manifest check on every launch: forced app update, then newer-files nag, then optional newer-APK note. Offline/error = let him in. */
    void checkUpdatesOnLaunch() {
        DailyCheck.schedule(this);
        if (Build.VERSION.SDK_INT >= 33 && !RcvSync.prefs(this).getBoolean("asked_notif", false)) {
            RcvSync.prefs(this).edit().putBoolean("asked_notif", true).apply();
            try { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77); } catch (Exception ignored) { }
        }
        new Thread(() -> {
            org.json.JSONObject ridx = RcvSync.fetch(this);
            if (ridx == null) return;
            final RcvSync.Diff rd = RcvSync.diff(this, ridx);
            if (!rd.seeded) { RcvSync.commit(this, rd); return; }
            String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
            if (rd.newFiles + rd.removed == 0 || today.equals(RcvSync.prefs(this).getString("banner_day", ""))) return;
            RcvSync.prefs(this).edit().putString("banner_day", today).apply();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                new Dlg(this).setTitle("ملفات ريسيفرات جديدة")
                    .setMessage(RcvSync.summary(rd))
                    .setPositiveButton("حدّث دلوقتي", (d, w) -> updateFiles())
                    .setNegativeButton("بعدين", null).show();
            });
        }, "rcv-check").start();
        Thread t = new Thread(() -> {
            final org.json.JSONObject manifest = FileUpdate.fetchManifest(this);
            // Licensing / remote-control gate: ban list, stop switch, activation. Fresh manifest wins;
            // the cached one still applies offline so a ban or a needed activation cannot be dodged by going offline.
            final org.json.JSONObject gateManifest = manifest != null ? manifest : FileUpdate.cachedManifest(this);
            final License.Verdict verdict = License.evaluate(this, gateManifest);
            if (verdict.state == License.BANNED || verdict.state == License.STOPPED || verdict.state == License.NEED_CODE) {
                runOnUiThread(() -> showGate(verdict));
                return;
            }
            // Fresh trial device: collect the customer profile once (required), then register the device once.
            if (verdict.state == License.TRIAL) {
                if (Proxy.hasProfile(this)) {
                    final org.json.JSONObject m2 = gateManifest;
                    new Thread(() -> regWithToast(this, m2), "reg").start();
                } else {
                    runOnUiThread(this::showProfileDialog);
                }
            }
            licenseOk = true;
            runOnUiThread(MainActivity.this::checkWhatsNew);
            DailyCheck.notifyAppUpdateIfNewer(this, manifest);
            if (manifest == null) return;
            final int minVersion = manifest.optInt("min_version", 0);
            final int apkVersion = manifest.optInt("apk_version", 0);
            final String apkUrl = manifest.optString("apk_url", "https://github.com/AhmedHassanAbdallah/Dish/releases/latest");
            final String whatsNew = manifest.optString("whats_new", "");
            final String filesNew = manifest.optString("files_whats_new", "");
            latestVersion = apkVersion;
            int current = 0;
            try { current = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception ignored) {}
            final int cur = current;
            if (cur > 0 && cur < minVersion) {
                forceUrl = apkUrl;
                forceNotes = whatsNew;
                runOnUiThread(this::showForceUpdate);
                return;
            }
            final java.util.List<org.json.JSONObject> stale = FileUpdate.outdated(this, manifest);
            if (!stale.isEmpty()) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new Dlg(this).setTitle("تحديث ملفات القنوات")
                        .setMessage("فيه " + stale.size() + " ملفات قنوات جديدة على GitHub. نزّلها دلوقتي؟" + (filesNew.isEmpty() ? "" : "\n\nالتحديث: " + filesNew))
                        .setPositiveButton("نزّل دلوقتي", (d, w) -> updateFiles())
                        .setNegativeButton("بعدين", null)
                        .show();
                });
            } else if (cur > 0 && apkVersion > cur) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new Dlg(this).setTitle("نسخة جديدة من البرنامج")
                        .setMessage("فيه نسخة أحدث من البرنامج على GitHub. تحب تنزّلها دلوقتي؟" + (latestVersion > 0 ? "\n\nالنسخة الجديدة: " + latestVersion : "") + (whatsNew.isEmpty() ? "" : "\n\nالجديد فيها: " + whatsNew))
                        .setPositiveButton("حدّث دلوقتي", (d, w) -> openUrl(apkUrl))
                        .setNegativeButton("بعدين", null)
                        .show();
                });
            }
        }, "file-update-check");
        t.setDaemon(true);
        t.start();
    }

    /** Blocking licensing/remote-control screen. Reappears on resume until resolved. */
    AlertDialog gateDialog = null;
    License.Verdict gate = null;

    void showGate(final License.Verdict v) {
        gate = v;
        if (isFinishing() || isDestroyed()) return;
        if (gateDialog != null && gateDialog.isShowing()) return;
        final boolean needsCode = v.state == License.NEED_CODE;
        LinearLayout box = vbox();
        box.setPadding(dp(8), dp(2), dp(8), 0);
        TextView msg = tv(v.message, 14, Theme.TXT, false);
        msg.setGravity(Gravity.CENTER);
        box.addView(msg);
        TextView dev = tv(License.deviceB32(this), 22, Theme.PUR, true);
        dev.setGravity(Gravity.CENTER);
        dev.setTextDirection(View.TEXT_DIRECTION_LTR);
        dev.setPadding(0, dp(12), 0, dp(2));
        box.addView(dev);
        String cName = "احمد حسن", cPhone = "01015421255";
        try {
            org.json.JSONObject m = FileUpdate.cachedManifest(this);
            if (m != null) {
                org.json.JSONObject ct = m.optJSONObject("contact");
                if (ct != null) {
                    cName = ct.optString("name", cName);
                    cPhone = ct.optString("phone", cPhone);
                }
            }
        } catch (Exception ignored) {}
        final String cPhoneF = cPhone;
        TextView hint = tv("ده رقم جهازك، ابعته لـ" + cName, 11, Theme.MUT, false);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint);
        TextView contact = tv(cName + "\n" + cPhone, 14, Theme.TXT, true);
        contact.setGravity(Gravity.CENTER);
        contact.setTextIsSelectable(true);
        contact.setPadding(0, dp(8), 0, 0);
        box.addView(contact);
        TextView devLine2 = tv("المطور: احمد حسن\n01015421255", 12, Theme.MUT, false);
        devLine2.setGravity(Gravity.CENTER);
        devLine2.setTextIsSelectable(true);
        devLine2.setPadding(0, dp(6), 0, 0);
        box.addView(devLine2);
        final EditText input = new EditText(this);
        input.setHint("الصق كود التفعيل هنا");
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.CENTER);
        input.setTextColor(Theme.TXT);
        input.setHintTextColor(Theme.MUT);
        input.setBackground(rr(Theme.BG, 12, Theme.LINE));
        input.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams ep = lp(-1, -2, 0);
        ep.topMargin = dp(12);
        box.addView(input, ep);
        if (!needsCode) input.setVisibility(View.GONE);
        String title = v.state == License.BANNED ? "النسخة دي متوقفة" : v.state == License.STOPPED ? "التطبيق متوقف" : "التفعيل مطلوب";
        Dlg b = new Dlg(this);
        b.setTitle(title);
        b.setView(box);
        if (needsCode) b.setPositiveButton("تفعيل", null);
        b.setNegativeButton("تواصل مع المطور", null);
        gateDialog = b.show();
        gateDialog.setCancelable(false);
        gateDialog.setCanceledOnTouchOutside(false);
        if (needsCode) gateDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String code = input.getText() == null ? "" : input.getText().toString();
            if (License.activate(this, code)) {
                gate = null;
                gateDialog.dismiss();
                showActivated(code);
            } else {
                input.setError("الكود غلط أو مش لهذا الجهاز");
            }
        });
        gateDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(x ->
            openUrl("https://wa.me/" + Wa.number(cPhoneF) + "?text=" + Uri.encode("رقم جهازي: " + License.deviceB32(this))));
    }

    /** Optional activation entry from the footer: same paste field, but cancelable. */
    void showActivateDialog() {
        if (isFinishing() || isDestroyed()) return;
        LinearLayout box = vbox();
        box.setPadding(dp(8), dp(2), dp(8), 0);
        TextView dev = tv(License.deviceB32(this), 22, Theme.PUR, true);
        dev.setGravity(Gravity.CENTER);
        dev.setTextDirection(View.TEXT_DIRECTION_LTR);
        dev.setPadding(0, dp(4), 0, dp(2));
        box.addView(dev);
        TextView hint = tv("ده رقم جهازك، ابعته للمطور يديك كود", 11, Theme.MUT, false);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint);
        final EditText input = new EditText(this);
        input.setHint("الصق كود التفعيل هنا");
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.CENTER);
        input.setTextColor(Theme.TXT);
        input.setHintTextColor(Theme.MUT);
        input.setBackground(rr(Theme.BG, 12, Theme.LINE));
        input.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams ep = lp(-1, -2, 0);
        ep.topMargin = dp(12);
        box.addView(input, ep);
        Dlg b = new Dlg(this);
        b.setTitle("تفعيل التطبيق");
        b.setView(box);
        b.setPositiveButton("تفعيل", null);
        b.setNegativeButton("إغلاق", null);
        final AlertDialog d = b.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String code = input.getText() == null ? "" : input.getText().toString();
            if (License.activate(this, code)) {
                d.dismiss();
                showActivated(code);
            } else {
                input.setError("الكود غلط أو مش لهذا الجهاز");
            }
        });
    }

    /** Success dialog right after a valid code: type, expiry date, days left. */
    void showActivated(String code) {
        if (isFinishing() || isDestroyed()) return;
        char t = License.codeType(code);
        long exp = License.verify(code, License.deviceBytes(this));
        String body;
        if (exp == Long.MAX_VALUE) {
            body = "النوع: مدى الحياة\nبدون تاريخ انتهاء";
        } else {
            long left = Math.max(0, (exp - License.trustedNow(this)) / 86400000L);
            body = "النوع: " + License.typeName(t) + "\nينتهي: " + License.dateOf(exp) + "\nباقي " + left + " يوم";
        }
        new Dlg(this).setTitle("تم التفعيل بنجاح ✓")
            .setMessage(body)
            .setPositiveButton("تمام", null).show();
    }

    /** Blocking screen: only way out is updating the app. Reappears on resume until the new version is installed. */
    void showForceUpdate() {
        if (isFinishing() || isDestroyed()) return;
        if (!FORCE_UPDATE) { showUpdateScreen(FileUpdate.cachedManifest(this), RemoteConfig.raw()); return; }
        if (forceDialog != null && forceDialog.isShowing()) return;
        forceDialog = updateSheet(0, forceUrl, latestVersion);
    }

    /**
     * One screen for all three places: the launch gate (mode 0, blocking), the "what is new" dialog
     * after an update (mode 1) and the manual check (mode 2). Title, features and CTA all come from
     * config.json, so the wording changes without a build.
     */
    AlertDialog updateSheet(int mode, final String url, int nv) {
        int cur = appVersionCode();
        boolean newest = mode == 2 && (nv <= 0 || nv <= cur);
        LinearLayout b = vbox();
        b.setPadding(dp(20), 0, dp(20), dp(4));
        b.addView(tv("النسخة الحالية: V." + cur, 14, Theme.TXT, true));
        TextView nx = tv(newest ? "أنت على آخر نسخة" : "النسخة الجديدة: V." + (nv > 0 ? nv : cur),
                16, newest ? Theme.GRN : Theme.PUR, true);
        nx.setPadding(0, dp(6), 0, dp(8));
        b.addView(nx);
        if (!newest) {
            for (String ln : RemoteConfig.arr("update.lines", WHATS_NEW)) {
                TextView li = tv(ln, 12, Theme.TXT, false);
                li.setPadding(0, dp(2), 0, dp(2));
                b.addView(li);
            }
            TextView cta = tv(RemoteConfig.s("update.cta", UPDATE_CTA), 13, Theme.PUR, true);
            cta.setPadding(0, dp(8), 0, dp(2));
            b.addView(cta);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(b);
        String title = mode == 0
                ? RemoteConfig.title("update.gate_title", "لازم تحدّث البرنامج", nv > 0 ? nv : cur)
                : "البحث عن تحديث";
        Dlg wb = new Dlg(this);
        wb.setTitle(title).setView(sv);
        if (!newest) wb.setPositiveButton(mode == 0 ? "تحديث الآن" : "تحديث الآن", (d, w) -> openUrl(url));
        if (mode != 0) wb.setNegativeButton("لاحقًا", null);
        AlertDialog d = wb.show();
        if (mode == 0) {
            d.setCancelable(false);
            d.setCanceledOnTouchOutside(false);
        }
        return d;
    }

    /** Date the manifest says this asset was last updated, or empty. */
    String manifestDate(String asset) {
        try {
            org.json.JSONObject manifest = FileUpdate.cachedManifest(this);
            if (manifest == null) return "";
            org.json.JSONArray files = manifest.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                org.json.JSONObject f = files.getJSONObject(i);
                if (asset.equals(f.optString("asset"))) return f.optString("date", "");
            }
        } catch (Exception ignored) {}
        return "";
    }

    /** True when the date is within the last 14 days. */
    boolean recentDate(String date) {
        if (date.isEmpty()) return false;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            f.setLenient(false);
            long days = (System.currentTimeMillis() - f.parse(date).getTime()) / 86400000L;
            return days >= 0 && days <= 14;
        } catch (Exception e) { return false; }
    }

    /** Red glowing "جديد" badge plus the update date, under a file row. */
    void addNewBadge(LinearLayout row, String date) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setPadding(0, dp(4), 0, 0);
        TextView badge = tv("جديد", 10, 0xFFFFFFFF, true);
        badge.setBackground(rr(Theme.RED, 10, 0));
        badge.setPadding(dp(8), dp(2), dp(8), dp(2));
        wrap.addView(badge);
        TextView d = tv("تحديث " + date, 11, Theme.MUT, false);
        d.setPadding(dp(8), dp(3), 0, 0);
        wrap.addView(d);
        row.addView(wrap);
    }

    void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (ActivityNotFoundException ignored) {}
    }

    /** True once the license/remote-control check let this launch through (no ban, no stop, no code needed). */
    volatile boolean licenseOk = false;
    /** Shows the "ما الجديد" dialog once per versionCode, including after a manual APK install. */
    boolean whatsNewShown = false;

    void checkWhatsNew() {
        if (whatsNewShown || !licenseOk || profileDialogShown || isFinishing() || isDestroyed()) return;
        int cur = 0;
        try { cur = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception ignored) {}
        if (cur <= 0) return;
        android.content.SharedPreferences p = getSharedPreferences("ui", 0);
        if (String.valueOf(cur).equals(p.getString("shown_vc", ""))) return;
        whatsNewShown = true;
        p.edit().putString("shown_vc", String.valueOf(cur)).apply();
        showUpdated(null, null, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (forceUrl != null) showForceUpdate();
        if (gate != null) showGate(gate);
        else checkWhatsNew();
        if (getIntent() != null && getIntent().getBooleanExtra("show_update", false)) {
            getIntent().removeExtra("show_update");
            showUpdatePrompt();
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i != null && i.getBooleanExtra("show_update", false)) {
            i.removeExtra("show_update");
            showUpdatePrompt();
        }
    }

    /** Manual check: fetch the manifest and the config fresh, then show what the new version carries. */
    void manualUpdateCheck(final TextView b) {
        final String old = b.getText().toString();
        b.setEnabled(false);
        b.setText("جارٍ البحث…");
        new Thread(new Runnable() {
            public void run() {
                final org.json.JSONObject m = FileUpdate.fetchManifest(MainActivity.this);
                final org.json.JSONObject c = RemoteConfig.fresh(MainActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        b.setEnabled(true);
                        b.setText(old);
                        if (m == null) { toast("تعذّر الاتصال، جرّب تاني"); return; }
                        showUpdateScreen(m, c);
                    }
                });
            }
        }, "update-check").start();
    }

    /** What this version has and what the newest one carries; every line comes from config.json. */
    void showUpdateScreen(org.json.JSONObject m, org.json.JSONObject c) {
        int nv = m == null ? 0 : m.optInt("apk_version", 0);
        String url = m == null ? "https://github.com/AhmedHassanAbdallah/Dish/releases/latest"
                : m.optString("apk_url", "https://github.com/AhmedHassanAbdallah/Dish/releases/latest");
        updateSheet(2, url, nv);
    }

    /** The update sheet opened by tapping the "تحديث جديد متاح" notification. */
    void showUpdatePrompt() {
        org.json.JSONObject m = FileUpdate.cachedManifest(this);
        final String url = m == null ? "https://github.com/AhmedHassanAbdallah/Dish/releases/latest"
                : m.optString("apk_url", "https://github.com/AhmedHassanAbdallah/Dish/releases/latest");
        int av = m == null ? 0 : m.optInt("apk_version", 0);
        if (av <= 0) av = latestVersion;
        new Dlg(this).setTitle("تحديث جديد متاح")
            .setMessage("النسخة V." + av + " جاهزة — اضغط للتحديث")
            .setPositiveButton("حدّث دلوقتي", (d, w) -> openUrl(url))
            .setNegativeButton("بعدين", null).show();
    }

    // ================= UI helpers =================
    GradientDrawable rr(int color, int r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Liquid-glass surface: translucent fill, soft top sheen, light rim (user 51491566). */
    android.graphics.drawable.Drawable glass(int color, float[] radii) {
        android.graphics.drawable.GradientDrawable base = new android.graphics.drawable.GradientDrawable();
        base.setColor(color);
        base.setCornerRadii(radii);
        base.setStroke(dp(1), Theme.dark(this) ? 0x2EFFFFFF : 0x59FFFFFF);
        android.graphics.drawable.GradientDrawable sheen = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.dark(this) ? 0x17FFFFFF : 0x40FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadii(radii);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, sheen});
    }

    android.graphics.drawable.Drawable glass(int color, int r) {
        float rad = dp(r);
        return glass(color, new float[]{rad, rad, rad, rad, rad, rad, rad, rad});
    }

    /** Floating liquid-glass violet arrow (bottom-left) that scrolls a long list to the very top (user 51460529, style 51472442). */
    android.graphics.drawable.Drawable arrowBg() {
        android.graphics.drawable.GradientDrawable outer = new android.graphics.drawable.GradientDrawable();
        outer.setShape(android.graphics.drawable.GradientDrawable.OVAL); outer.setColor(0xFF1E1633);
        android.graphics.drawable.GradientDrawable mid = new android.graphics.drawable.GradientDrawable();
        mid.setShape(android.graphics.drawable.GradientDrawable.OVAL); mid.setColor(0xFFFFFFFF);
        android.graphics.drawable.GradientDrawable in = new android.graphics.drawable.GradientDrawable();
        in.setShape(android.graphics.drawable.GradientDrawable.OVAL); in.setColor(Theme.PUR | 0xFF000000);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer, mid, in});
        ld.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        ld.setLayerInset(2, dp(4), dp(4), dp(4), dp(4));
        return ld;
    }

    /** A floating liquid-glass violet arrow button (44dp, ring style). */
    TextView arrowFab(String glyph) {
        TextView b = tv(glyph, 22, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(arrowBg());
        b.setElevation(dp(10));
        return b;
    }

    /**
     * The two floating arrows on a long scrollable list: up at the bottom-left,
     * down at the bottom-right, each shown only when there is more to reach
     * (user 56739327: the two arrows must never sit on top of each other).
     */
    void scrollTopButton(FrameLayout parent, final ScrollView sv) {
        final TextView up = arrowFab("\u2191");
        final TextView dn = arrowFab("\u2193");
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.LEFT);
        fp.leftMargin = dp(14);
        fp.bottomMargin = dp(14);
        FrameLayout.LayoutParams fp2 = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.RIGHT);
        fp2.rightMargin = dp(14);
        fp2.bottomMargin = dp(14);
        up.setVisibility(View.GONE);
        dn.setVisibility(View.GONE);
        final Runnable sync = () -> {
            int y = sv.getScrollY();
            android.view.View child = sv.getChildAt(0);
            int content = child == null ? 0 : child.getHeight();
            int view = sv.getHeight();
            up.setVisibility(y > dp(300) ? View.VISIBLE : View.GONE);
            dn.setVisibility(content - (y + view) > dp(300) ? View.VISIBLE : View.GONE);
        };
        sv.getViewTreeObserver().addOnScrollChangedListener(sync::run);
        sv.getViewTreeObserver().addOnGlobalLayoutListener(sync::run);
        up.setOnClickListener(v -> sv.smoothScrollTo(0, 0));
        dn.setOnClickListener(v -> {
            android.view.View child = sv.getChildAt(0);
            sv.smoothScrollTo(0, child == null ? 0 : Math.max(0, child.getHeight() - sv.getHeight()));
        });
        parent.addView(up, fp);
        parent.addView(dn, fp2);
    }

    /** Stack a line right-aligned like the Arabic rows, whatever language it starts with (user 51349908). */
    TextView right(TextView t) {
        t.setGravity(Gravity.RIGHT);
        return t;
    }

    TextView pill(String s, boolean filled) {
        TextView t = tv(s, 14, filled ? 0xFFFFFFFF : Theme.PUR, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(glass(filled ? Theme.PUR : Theme.PUR_L, 12));
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        return t;
    }

    LinearLayout.LayoutParams lp(int w, int h, float wt) { return new LinearLayout.LayoutParams(w, h, wt); }

    LinearLayout vbox() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout hbox() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    View card(View inner) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(glass(Theme.CARD, 16));
        f.addView(inner);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(10), dp(6), dp(10), dp(6));
        f.setLayoutParams(p);
        return f;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    Dialog sheet(String ttl, String sub, View body, boolean tall, String okLabel, final Act ok) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = vbox();
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        float r = dp(22);
        box.setBackground(glass(Theme.CARD, new float[]{r, r, r, r, 0, 0, 0, 0}));
        LinearLayout hd = hbox();
        hd.setPadding(dp(14), dp(14), dp(14), dp(8));
        TextView tile = tv("\u2726", 20, 0xFFFFFFFF, true);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(rr(Theme.PUR, 12, 0));
        hd.addView(tile, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout tc = vbox();
        tc.setPadding(dp(10), 0, dp(10), 0);
        tc.addView(tv(ttl, 17, Theme.TXT, true));
        if (sub != null) tc.addView(tv(sub, 12, Theme.MUT, false));
        hd.addView(tc, lp(0, -2, 1));
        TextView x = tv("\u2715", 20, Theme.MUT, false);
        x.setPadding(dp(8), dp(4), dp(8), dp(4));
        x.setOnClickListener(v -> d.dismiss());
        hd.addView(x);
        box.addView(hd);
        if (tall) box.addView(body, lp(-1, 0, 1));
        else {
            ScrollView sv = new ScrollView(this);
            sv.addView(body);
            box.addView(sv, lp(-1, -2, 0));
        }
        LinearLayout ft = hbox();
        ft.setPadding(dp(14), dp(8), dp(14), dp(14));
        if (ok != null) {
            TextView b = pill(okLabel, true);
            b.setOnClickListener(v -> { if (ok.run()) d.dismiss(); });
            ft.addView(b, lp(0, -2, 2));
        }
        TextView c = pill("إغلاق", false);
        c.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams cp = lp(0, -2, 1);
        cp.setMargins(dp(8), 0, 0, 0);
        ft.addView(c, cp);
        box.addView(ft);
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        d.show();
        int sh = getResources().getDisplayMetrics().heightPixels;
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, tall ? (int) (sh * 0.9) : WindowManager.LayoutParams.WRAP_CONTENT);
        w.setGravity(Gravity.BOTTOM);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return d;
    }

    EditText edit(String text, String hint, int type) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(Theme.TXT);
        e.setHintTextColor(Theme.MUT);
        e.setTextSize(15);
        e.setBackground(rr(Theme.FIELD, 10, Theme.LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    View label(String s) {
        TextView t = tv(s, 12, Theme.MUT, true);
        t.setPadding(dp(4), dp(10), dp(4), dp(4));
        return t;
    }

    // ================= home =================
    static final Chipset[] TYPES = {
        new SunplusChipset(),
        new TwinChipset(),
        new ChmaxChipset(),
        new GxChipset(),
        new HisiChipset(),
        new HisiDbChipset(),
        new TllChipset(),
        new SamsungTvChipset(),
        new PlaceholderChipset("rcvfiles", "ملفات الريسيفرات", "تنزيل أحدث ملف قنوات لريسيفرك (تنزيل فقط)"),
        new SoftwareChipset()
    };
    /** Home order requested by the owner (56796942); HiSilicon xml stays after db until he answers. */
    static final String[] HOME_ORDER_BUILTIN = {"sunplus", "twin", "chmax", "gx", "hisi", "hisidb", "lgtv", "samsungtv", "rcvfiles", "software"};
    static String[] HOME_ORDER = HOME_ORDER_BUILTIN;
    Chipset byId(String id) {
        for (Chipset c : TYPES) if (id.equals(c.id())) return c;
        return null;
    }
    Chipset chipset = TYPES[0];
    int gxIndex() { for (int i = 0; i < TYPES.length; i++) if (TYPES[i] instanceof GxChipset) return i; return 0; }
    int chmaxIndex() { for (int i = 0; i < TYPES.length; i++) if (TYPES[i] instanceof ChmaxChipset) return i; return 0; }
    static String homeFormats(String id) {
        switch (id) {
            case "sunplus": return "BIN (db15)";
            case "twin": return "DB (SQLite)";
            case "chmax": return "CHL / QMax / Salik / Ali";
            case "gx": return "Sdx / GX / QMax / Salik";
            case "hisi": return "XML (channel_list.xml)";
            case "hisidb": return "NSVC / DB (SQLite)";
            case "lgtv": return "TLL (GlobalClone)";
            case "samsungtv": return "ZIP (Channel_list_T)";
        }
        return null;
    }

    static String[] homeName(String id) {
        switch (id) {
            case "sunplus": return new String[]{"صن بلص", "Sunplus"};
            case "twin": return new String[]{"توين", "Twin"};
            case "chmax": return new String[]{"سي اتش ماكس", "CHMAX"};
            case "gx": return new String[]{"جي اكس", "GX"};
            case "hisi": return new String[]{"هاي سيليكون", "HiSilicon xml"};
            case "hisidb": return new String[]{"هاي سيليكون", "HiSilicon db"};
            case "lgtv": return new String[]{"ال جي", "LG"};
            case "samsungtv": return new String[]{"سامسونج", "Samsung"};
        }
        return null;
    }
    int hisiIndex() { for (int i = 0; i < TYPES.length; i++) if (TYPES[i] instanceof HisiChipset) return i; return 0; }

    void showHome() {
        homeShown = true;
        backStack.clear();
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        FrameLayout themeBar = new FrameLayout(this);
        TextView themeBtn = pill(ht("buttons", "theme", "المظهر: ") + Theme.modeName(this), false);
        themeBtn.setTextSize(13);
        themeBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        themeBtn.setOnClickListener(v -> themeSheet());
        FrameLayout.LayoutParams themeLp = new FrameLayout.LayoutParams(-2, -2);
        themeLp.gravity = Gravity.LEFT;
        themeBar.addView(themeBtn, themeLp);
        l.addView(themeBar);
        // manual update check, right under the theme control
        LinearLayout updBar = hbox();
        updBar.setPadding(0, dp(6), 0, dp(2));
        TextView updBtn = pill(ht("buttons", "update_check", "\uD83D\uDD0D البحث عن تحديث"), false);
        updBtn.setTextSize(13);
        updBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        updBtn.setOnClickListener(v -> manualUpdateCheck(updBtn));
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(-2, -2);
        updBar.addView(updBtn, uLp);
        l.addView(updBar);
        TextView t = tv(ht("header", "title", "اختر نوع الريسيفر"), 24, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = tv(ht("header", "sub", "اضغط على النوع المناسب لجهازك"), 14, Theme.MUT, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(4), 0, dp(10));
        l.addView(sub);
        String bannerText = RemoteConfig.s("banner.text", "");
        if (bannerText != null) {
            bannerText = bannerText.trim();
            if (bannerText.length() > 120) bannerText = bannerText.substring(0, 120);
        }
        if (bannerText != null && !bannerText.isEmpty()) {
            LinearLayout bc = vbox();
            bc.setPadding(dp(14), dp(10), dp(14), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Theme.CARD_ALT); bg.setCornerRadius(dp(16)); bg.setStroke(dp(1), Theme.accent(this));
            bc.setBackground(bg);
            TextView bt = tv(bannerText, 15, Theme.TXT, true);
            bt.setGravity(Gravity.CENTER);
            bc.addView(bt);
            String bs = RemoteConfig.s("banner.sub", "");
            if (bs != null && !bs.trim().isEmpty()) {
                if (bs.length() > 120) bs = bs.substring(0, 120);
                TextView b2 = tv(bs.trim(), 12, Theme.MUT, false);
                b2.setGravity(Gravity.CENTER);
                b2.setPadding(0, dp(3), 0, 0);
                bc.addView(b2);
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.setMargins(dp(10), 0, dp(10), dp(10));
            l.addView(bc, blp);
        }
        TextView ready = pill(ht("buttons", "starters", "ابدأ بملف جاهز"), true);
        ready.setTextSize(18);
        ready.setPadding(dp(16), dp(16), dp(16), dp(16));
        ready.setOnClickListener(v -> starterSheet());
        LinearLayout.LayoutParams readyParams = new LinearLayout.LayoutParams(-1,-2);
        readyParams.setMargins(dp(10),dp(6),dp(10),dp(12));
        l.addView(ready,readyParams);
        TextView update = pill(ht("buttons", "files_update", "تحديث ملفات القنوات"),false);
        final String updBase = ht("buttons", "files_update", "تحديث ملفات القنوات");
        new Thread(() -> {
            try {
                org.json.JSONObject cm = FileUpdate.cachedManifest(this);
                if (cm == null) return;
                final int n = FileUpdate.outdated(this, cm).size();
                if (n > 0) runOnUiThread(() -> update.setText("\uD83D\uDD14 " + updBase + " (" + n + " جديد)"));
            } catch (Throwable ignore) { }
        }).start();
        update.setOnClickListener(v -> updateFiles());
        LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(-1,-2);up.setMargins(dp(10),0,dp(10),dp(12));l.addView(update,up);
        TextView help = pill(ht("buttons", "receiver_guide", "كيف أعرف نوع ريسيفري"),false);
        help.setOnClickListener(v -> receiverGuide());
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(dp(10),0,dp(10),dp(12));l.addView(help,hp);
        TextView inspect=pill(ht("buttons", "inspect", "افحص نوع الملف"),false);inspect.setOnClickListener(v->pickFile(REQ_INSPECT));
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,-2);ip.setMargins(dp(10),0,dp(10),dp(10));l.addView(inspect,ip);
        TextView pull=pill(ht("buttons", "pull_guide", "كيف أسحب ملف القنوات؟"),false);pull.setOnClickListener(v->pullGuide());
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.setMargins(dp(10),0,dp(10),dp(12));l.addView(pull,pp);
        l.addView(libraryHomeCard());
        for (int i = 0; i < HOME_ORDER.length; i++) {
            final Chipset cs = byId(HOME_ORDER[i]);
            if (cs == null) continue;
            boolean hiddenTile = false;
            for (String h : HIDDEN_TILES) if (h.equals(cs.id())) hiddenTile = true;
            if (hiddenTile) continue;
            if ("lgtv".equals(cs.id())) {
                LinearLayout smartRow = hbox();
                smartRow.setGravity(Gravity.CENTER);
                smartRow.setPadding(0, dp(12), 0, dp(8));
                smartRow.addView(new TvView(this, ht("smart", "icon", "TV"), Theme.PUR), new LinearLayout.LayoutParams(dp(48), dp(34)));
                TextView smartTitle = tv(ht("smart", "title", "شاشات ريسيفر داخلي"), 18, Theme.TXT, true);
                smartTitle.setPadding(dp(10), 0, 0, 0);
                smartRow.addView(smartTitle);
                l.addView(smartRow);
            }
            LinearLayout row = hbox();
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            LinearLayout txt = vbox();
            String csTitleRaw = RemoteConfig.s("home.texts.chipsets." + cs.id() + ".title", null);
            boolean csTitleSet = csTitleRaw != null && !csTitleRaw.trim().isEmpty();
            TextView tt = tv(csTitleSet ? ht("chipsets." + cs.id(), "title", cs.title()) : cs.title(), 18, Theme.TXT, true);
            {
                String[] hn = homeName(cs.id());
                if (hn != null) {
                    String first = csTitleSet ? ht("chipsets." + cs.id(), "title", hn[0]) : hn[0];
                    android.text.SpannableStringBuilder sbn = new android.text.SpannableStringBuilder(first);
                    if (!hn[1].isEmpty()) {
                        int st0 = sbn.length() + 1;
                        sbn.append("  ").append(hn[1]);
                        sbn.setSpan(new android.text.style.ForegroundColorSpan(Theme.PUR), st0, sbn.length(), 0);
                    }
                    tt.setText(sbn);
                }
            }
            txt.addView(tt);
            boolean fileCard = "rcvfiles".equals(cs.id());
            TextView st = tv(fileCard ? ht("chipsets." + cs.id(), "sub", "تنزيل ملفات") : ht("chipsets." + cs.id(), "sub", cs.subtitle()), 13, (cs.active() || fileCard) ? Theme.GRN : Theme.WARN_TXT, true);
            st.setPadding(0, dp(2), 0, dp(4));
            txt.addView(st);
            txt.addView(tv(ht("chipsets." + cs.id(), "desc", cs.example()), 12, Theme.MUT, false));
            String fmts = homeFormats(cs.id());
            if (fmts != null) {
                TextView fb = tv(fmts, 12, Theme.PUR, true);
                fb.setTextDirection(View.TEXT_DIRECTION_LTR);
                fb.setBackground(rr(Theme.PUR_L, 8, Theme.PUR));
                fb.setPadding(dp(10), dp(5), dp(10), dp(5));
                LinearLayout.LayoutParams fbp = new LinearLayout.LayoutParams(-2, -2);
                fbp.topMargin = dp(8);
                txt.addView(fb, fbp);
            }
            row.addView(txt, lp(0, -2, 1));
            String iconBase = "lgtv".equals(cs.id()) ? "LG" : "samsungtv".equals(cs.id()) ? "Samsung" : "sunplus".equals(cs.id()) ? "SUNPLUS" : "twin".equals(cs.id()) ? "TWIN" : "chmax".equals(cs.id()) ? "CHMAX" : "gx".equals(cs.id()) ? "GX" : "hisi".equals(cs.id()) ? "XML" : "hisidb".equals(cs.id()) ? "DB" : "software".equals(cs.id()) ? "SOFT" : "";
            String iconLabel = ht("chipsets." + cs.id(), "icon", iconBase);
            View icon = "lgtv".equals(cs.id()) ? new TvView(this, iconLabel, Theme.PUR) : "samsungtv".equals(cs.id()) ? new TvView(this, iconLabel, Theme.PUR) : "rcvfiles".equals(cs.id()) ? new ReceiverView(this, Theme.PUR) : new RemoteView(this, "twin".equals(cs.id()) ? 1 : "chmax".equals(cs.id()) || "gx".equals(cs.id()) || "hisi".equals(cs.id()) || "hisidb".equals(cs.id()) || "software".equals(cs.id()) ? 2 : 0, (cs.active() || fileCard) ? Theme.PUR : Theme.MUT, iconLabel);
            row.addView(icon, new LinearLayout.LayoutParams(dp(78), dp(150)));
            View cd = card(row);
            if (!cs.active() && !fileCard) cd.setAlpha(0.6f);
            cd.setOnClickListener(v -> {
                if ("software".equals(cs.id())) showSoftware();
                else if ("hisi".equals(cs.id())) showHisi();
                else if ("rcvfiles".equals(cs.id())) showReceivers(false);
                else if ("lgtv".equals(cs.id())) smartTvSheet("lg");
                else if ("samsungtv".equals(cs.id())) smartTvSheet("samsung");
                else if (cs.active()) { chipset = cs; showOpen(); }
                else new Dlg(this).setMessage("قريباً، جاري الإضافة...").setPositiveButton("حسناً", null).show();
            });
            l.addView(cd);
        }
        LinearLayout mrow = hbox();
        mrow.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout mtxt = vbox();
        mtxt.addView(tv(ht("merge", "title", "دمج ملفات القنوات"), 18, Theme.TXT, true));
        TextView mst = tv(ht("merge", "sub", "اجمع كذا ملف في ملف واحد بدون تكرار"), 13, Theme.GRN, true);
        mst.setPadding(0, dp(2), 0, dp(4));
        mtxt.addView(mst);
        mtxt.addView(tv(ht("merge", "desc", "صن بلص / CHMax / HiSilicon"), 12, Theme.MUT, false));
        mrow.addView(mtxt, lp(0, -2, 1));
        mrow.addView(new TvView(this, ht("merge", "icon", "MIX"), Theme.PUR), new LinearLayout.LayoutParams(dp(78), dp(150)));
        View mcard = card(mrow);
        mcard.setOnClickListener(v -> mergeSheet());
        if (!hiddenCard("merge")) l.addView(mcard);
        LinearLayout crow = hbox();
        crow.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout ctxt = vbox();
        TextView ctt = tv(ht("convert", "title", "المحول جميع الصيغ"), 18, Theme.TXT, true);
        ctxt.addView(ctt);
        TextView cst = tv(ht("convert", "sub", "حوّل أي صيغة لأي صيغة"), 13, Theme.GRN, true);
        cst.setPadding(0, dp(2), 0, dp(4));
        ctxt.addView(cst);
        ctxt.addView(tv(ht("convert", "desc", "CHMAX / Hisilicon / GX / db / Sunplus"), 12, Theme.MUT, false));
        crow.addView(ctxt, lp(0, -2, 1));
        crow.addView(new TvView(this, ht("convert", "icon", "CONVERT"), Theme.PUR), new LinearLayout.LayoutParams(dp(78), dp(150)));
        View ccard = card(crow);
        ccard.setOnClickListener(v -> pickFile(REQ_CONV_PICK));
        if (!hiddenCard("convert")) l.addView(ccard);
        LinearLayout drow = hbox();
        drow.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout dtxt = vbox();
        dtxt.addView(tv(ht("dish", "title", "ضبط الطبق"), 18, Theme.TXT, true));
        TextView dst = tv(ht("dish", "sub", "اختار القمر ومكانك وهيقولك اتجاه الطبق"), 13, Theme.GRN, true);
        dst.setPadding(0, dp(2), 0, dp(4));
        dtxt.addView(dst);
        dtxt.addView(tv(ht("dish", "desc", "بوصلة وزاوية ميل • مساعد تقريبي"), 12, Theme.MUT, false));
        drow.addView(dtxt, lp(0, -2, 1));
        drow.addView(new TvView(this, ht("dish", "icon", "DISH"), Theme.PUR), new LinearLayout.LayoutParams(dp(78), dp(150)));
        View dcard = card(drow);
        dcard.setOnClickListener(v -> startActivity(new android.content.Intent(this, DishActivity.class)));
        if (!hiddenCard("dish")) l.addView(dcard);
        l.addView(donationCard());
        l.addView(homeFooter());
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    void themeSheet() {
        String[] names = {"تلقائي", "فاتح", "داكن"};
        new Dlg(this).setTitle("المظهر").setSingleChoiceItems(names, Theme.mode(this), (d, which) -> {
            getSharedPreferences("s", 0).edit().putInt("themeMode", which).apply();
            LauncherIcon.sync(this);
            d.dismiss();
            recreate();
        }).show();
    }

    View donationCard() {
        LinearLayout box = vbox();
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackground(rr(Theme.CARD, 22, Theme.LINE));
        LinearLayout.LayoutParams bp = lp(-1, -2, 0);
        bp.setMargins(dp(2), 0, dp(2), dp(10));
        box.setLayoutParams(bp);
        // Optional remote override from the cached manifest ("donation": {title, subtitle, note, number}).
        org.json.JSONObject dnr = null;
        try { org.json.JSONObject m = FileUpdate.cachedManifest(this); if (m != null) dnr = m.optJSONObject("donation"); } catch (Exception ignored) {}
        String dTitle = dnr != null ? dnr.optString("title", RemoteConfig.s("support.title", "احمد حسن")) : RemoteConfig.s("support.title", "احمد حسن");
        String dSub = dnr != null ? dnr.optString("subtitle", RemoteConfig.s("support.subtitle", "دعمك يساعدنا")) : RemoteConfig.s("support.subtitle", "دعمك يساعدنا");
        TextView free = tv(dTitle, 18, Theme.TXT, true);
        free.setGravity(Gravity.CENTER);
        box.addView(free);
        TextView help = tv(dSub, 14, Theme.PUR, true);
        help.setGravity(Gravity.CENTER);
        help.setPadding(0, dp(5), 0, dp(6));
        box.addView(help);
        TextView number = tv(donationNumber(), 15, Theme.TXT, true);
        number.setTextDirection(View.TEXT_DIRECTION_LTR);
        number.setGravity(Gravity.CENTER);
        number.setPadding(0, 0, 0, dp(10));
        box.addView(number);
        LinearLayout row = hbox();
        row.setGravity(Gravity.CENTER);
        TextView vodafone = donationBadge("Vodafone Cash", 0xFFE60000, VODAFONE_PACKAGE);
        row.addView(vodafone, lp(0, -2, 1));
        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        TextView insta = donationBadge("InstaPay", Theme.PUR, INSTAPAY_PACKAGE);
        row.addView(insta, lp(0, -2, 1));
        box.addView(row);
        return box;
    }

    TextView donationBadge(String name, int color, final String packageName) {
        TextView b = tv(name, 14, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rr(color, 14, 0));
        b.setPadding(dp(8), dp(12), dp(8), dp(12));
        b.setContentDescription(name + " انسخ الرقم وافتح التطبيق");
        b.setOnClickListener(v -> copyDonationAndOpen(packageName));
        return b;
    }

    /** Donation number: manifest override when present, else the hardcoded one. */
    String donationNumber() {
        try {
            org.json.JSONObject m = FileUpdate.cachedManifest(this);
            if (m != null) {
                org.json.JSONObject d = m.optJSONObject("donation");
                if (d != null) { String n = d.optString("number", ""); if (!n.isEmpty()) return n; }
            }
        } catch (Exception ignored) {}
        return "01015421255";
    }

    void copyDonationNumber() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Donation number", donationPayNumber()));
        toast("تم نسخ الرقم");
    }

    /** What the InstaPay/Vodafone buttons copy: manifest donation.pay_number when set, else the displayed number. */
    String donationPayNumber() {
        try {
            org.json.JSONObject m = FileUpdate.cachedManifest(this);
            if (m != null) {
                org.json.JSONObject d = m.optJSONObject("donation");
                if (d != null) { String n = d.optString("pay_number", ""); if (!n.isEmpty()) return n; }
            }
        } catch (Exception ignored) {}
        return "01015421255";
    }

    /** Required name + phone on a fresh trial device; feeds the trial registry. */
    boolean profileDialogShown = false;

    void showProfileDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (Proxy.hasProfile(this)) return;
        profileDialogShown = true;
        LinearLayout box = vbox();
        box.setPadding(dp(4), dp(2), dp(4), 0);
        final EditText name = edit("", "الاسم", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(name, lp(-1, -2, 0));
        View gap = new View(this);
        box.addView(gap, new LinearLayout.LayoutParams(1, dp(8)));
        final EditText phone = edit("", "رقم الموبايل", InputType.TYPE_CLASS_PHONE);
        phone.setTextDirection(View.TEXT_DIRECTION_LTR);
        box.addView(phone, lp(-1, -2, 0));
        TextView consent = tv("بنستخدم اسمك ورقمك ونوع جهازك وبلدك للتفعيل والدعم بس", 11, Theme.MUT, false);
        consent.setGravity(Gravity.CENTER);
        consent.setPadding(0, dp(10), 0, 0);
        box.addView(consent);
        Dlg b = new Dlg(this);
        b.setTitle("بياناتك");
        b.setView(box);
        b.setPositiveButton("تمام", null);
        final AlertDialog d = b.show();
        d.setCancelable(false);
        d.setCanceledOnTouchOutside(false);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String nm = name.getText() == null ? "" : name.getText().toString().trim();
            String ph = phone.getText() == null ? "" : phone.getText().toString().trim().replaceAll("[\\s-]", "");
            if (nm.isEmpty()) { name.setError("اكتب اسمك"); return; }
            if (ph.length() < 10 || ph.length() > 15 || !ph.matches("\\+?[0-9]+")) { phone.setError("اكتب رقم موبايل صحيح"); return; }
            Proxy.saveProfile(this, nm, ph);
            d.dismiss();
            toast("تمام يا " + nm);
            final org.json.JSONObject m = FileUpdate.cachedManifest(this);
            new Thread(() -> regWithToast(this, m), "reg").start();
        });
    }

    /** Register in the background, then show the result so a test run tells us what happened. */
    void regWithToast(final android.content.Context ctx, final org.json.JSONObject m) {
        final String st = Proxy.registerOnce(ctx, m);
                runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if ("ok".equals(st) || "exists".equals(st)) toast("تم تسجيل الجهاز ✓");
            else if (!"already".equals(st)) toast("فشل التسجيل (" + st + ") — هيتحاول تاني مع كل فتحة");
        });
    }

    void copyDonationAndOpen(String packageName) {
        copyDonationNumber();
        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch != null) {
            try { startActivity(launch); return; } catch (Exception ignored) { }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + packageName)));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + packageName)));
        }
    }

    View libraryHomeCard() {
        LinearLayout row = hbox();
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        TextView icon = tv("✦", 20, 0xFFFFFFFF, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rr(Theme.PUR, 12, 0));
        row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout text = vbox();
        text.setPadding(dp(12), 0, dp(12), 0);
        text.addView(tv("ملفاتي", 17, Theme.TXT, true));
        text.addView(tv("ملفاتك المحفوظة على هذا الهاتف", 12, Theme.MUT, false));
        row.addView(text, lp(0, -2, 1));
        TextView arrow = tv("‹", 28, Theme.MUT, false);
        row.addView(arrow);
        View card = card(row);
        card.setOnClickListener(v -> librarySheet());
        return card;
    }

    void librarySheet() {
        final Dialog[] dlg = new Dialog[1];
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(16));
        TextView note = tv("كل نسخة محفوظة هنا تبقى على الهاتف فقط، والملف الأصلي لا يتغير.", 13, Theme.MUT, false);
        note.setGravity(Gravity.RIGHT);
        note.setPadding(dp(4), dp(4), dp(4), dp(10));
        b.addView(note);
        List<Library.Entry> entries = Library.list(this);
        if (entries.isEmpty()) {
            TextView empty = tv("لا توجد ملفات محفوظة بعد", 15, Theme.MUT, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(10), dp(40), dp(10), dp(40));
            b.addView(empty);
        } else {
            for (Library.Entry e : entries) b.addView(libraryRow(e, dlg));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(b);
        dlg[0] = sheet("ملفاتي", "نسخك الخاصة على الهاتف", sv, true, null, null);
    }

    View libraryRow(final Library.Entry e, final Dialog[] dlg) {
        LinearLayout row = vbox();
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackground(rr(Theme.FIELD, 16, Theme.LINE));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 0, 0, dp(10));
        row.setLayoutParams(p);
        row.setOnClickListener(v -> { if (dlg[0] != null) dlg[0].dismiss(); openLibraryEntry(e); });
        TextView name = tv(e.name, 16, Theme.TXT, true);
        row.addView(name);
        TextView meta = tv(e.family + " • " + Library.date(e), 12, Theme.MUT, false);
        meta.setPadding(0, dp(4), 0, dp(8));
        row.addView(meta);
        LinearLayout actions = hbox();
        actions.addView(libraryAction("فتح", () -> { if (dlg[0] != null) dlg[0].dismiss(); openLibraryEntry(e); }), lp(0, -2, 1));
        actions.addView(libraryAction("تغيير الاسم", () -> renameLibraryEntry(e, dlg)), lp(0, -2, 1));
        actions.addView(libraryAction("تصدير", () -> exportLibraryEntry(e)), lp(0, -2, 1));
        actions.addView(libraryAction("حذف", () -> deleteLibraryEntry(e, dlg)), lp(0, -2, 1));
        row.addView(actions);
        return row;
    }

    TextView libraryAction(String label, Runnable run) {
        TextView b = tv(label, 12, Theme.TXT, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rr(Theme.CARD, 10, Theme.LINE));
        b.setPadding(dp(4), dp(9), dp(4), dp(9));
        LinearLayout.LayoutParams p = lp(0, -2, 1);
        p.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(p);
        b.setOnClickListener(v -> run.run());
        return b;
    }

    void saveCurrentLibraryPrompt() {
        if (db == null) { toast("افتح ملفاً أولاً"); return; }
        EditText input = edit(fileName, "اسم النسخة", InputType.TYPE_CLASS_TEXT);
        new Dlg(this).setTitle("حفظ نسخة في ملفاتي")
            .setMessage("سنحفظ نسخة جديدة داخل التطبيق. الملف الأصلي لا يتغير.")
            .setView(input)
            .setPositiveButton("حفظ", (dialog, which) -> {
                try {
                    Library.Entry e = Library.save(this, input.getText().toString(), db.write());
                    toast("تم الحفظ في ملفاتي: " + e.name);
                } catch (Exception e) { toast("خطأ: " + e.getMessage()); }
            }).setNegativeButton("إلغاء", null).show();
    }

    void saveGxLibraryPrompt() {
        if (gxWork == null) { toast("افتح ملف GX أولاً"); return; }
        EditText input = edit(gxFileName, "اسم النسخة", InputType.TYPE_CLASS_TEXT);
        new Dlg(this).setTitle("حفظ نسخة في ملفاتي")
            .setMessage("سنحفظ نسخة جديدة داخل التطبيق. الملف الأصلي لا يتغير.")
            .setView(input)
            .setPositiveButton("حفظ", (dialog, which) -> {
                try {
                    Library.Entry e = Library.save(this, input.getText().toString(), gxWork.write());
                    toast("تم الحفظ في ملفاتي: " + e.name);
                } catch (Exception e) { toast("خطأ: " + e.getMessage()); }
            }).setNegativeButton("إلغاء", null).show();
    }

    void openLibraryEntry(Library.Entry e) {
        try {
            byte[] raw = Library.read(this, e);
            if ("sunplus".equals(e.type)) {
                chipset = TYPES[0];
                db = Db.parse(raw);
                fileName = e.name;
                sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
                fScr = 0; fHd = 0; fFav = -1;
                showEditor();
            } else if ("lgtv".equals(e.type) || "samsungtv".equals(e.type)) {
                java.io.File f = new java.io.File(getCacheDir(), "lgtv".equals(e.type) ? "tll_work.TLL" : "samsung_work.zip");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                fo.write(raw); fo.close();
                Intent it = new Intent(this, TwinActivity.class);
                it.putExtra("path", f.getPath());
                it.putExtra("name", e.name);
                startActivity(it);
            } else if ("twin".equals(e.type)) {
                java.io.File f = new java.io.File(getCacheDir(), "twin_work.db");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                fo.write(raw); fo.close();
                Intent it = new Intent(this, TwinActivity.class);
                it.putExtra("path", f.getPath());
                it.putExtra("name", e.name);
                startActivity(it);
            } else if ("gx".equals(e.type) || "chmax".equals(e.type)) {
                chipset = "gx".equals(e.type) ? TYPES[gxIndex()] : TYPES[chmaxIndex()];
                db = "gx".equals(e.type) ? GxDb.parse(raw) : ChmaxDb.from(Chmax.parse(raw));
                fileName = e.name;
                sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
                fScr = 0; fHd = 0; fFav = -1;
                showEditor();
            } else {
                toast("هذا النوع غير مدعوم للفتح");
            }
        } catch (Exception error) { toast("خطأ: " + error.getMessage()); }
    }

    void renameLibraryEntry(Library.Entry e, Dialog[] dlg) {
        EditText input = edit(e.name, "اسم النسخة", InputType.TYPE_CLASS_TEXT);
        new Dlg(this).setTitle("تغيير الاسم").setView(input)
            .setPositiveButton("حفظ", (dialog, which) -> {
                try {
                    Library.rename(this, e, input.getText().toString());
                    if (dlg[0] != null) dlg[0].dismiss();
                    librarySheet();
                } catch (Exception error) { toast("خطأ: " + error.getMessage()); }
            }).setNegativeButton("إلغاء", null).show();
    }

    void deleteLibraryEntry(Library.Entry e, Dialog[] dlg) {
        new Dlg(this).setTitle("حذف الملف")
            .setMessage("سيُحذف هذا الملف من ملفاتي فقط. الملف الأصلي خارج التطبيق لا يتغير.")
            .setPositiveButton("حذف", (dialog, which) -> {
                try {
                    Library.delete(this, e);
                    if (dlg[0] != null) dlg[0].dismiss();
                    librarySheet();
                } catch (Exception error) { toast("خطأ: " + error.getMessage()); }
            }).setNegativeButton("إلغاء", null).show();
    }

    void exportLibraryEntry(Library.Entry e) {
        pendingLibraryExport = e;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, e.name + Library.extension(e));
        startActivityForResult(intent, REQ_LIBRARY_EXPORT);
    }

    void reportSheet() {
        reportAttachments.clear();
        LinearLayout b = vbox();
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        b.setPadding(dp(16), 0, dp(16), dp(12));
        TextView intro = tv("اكتب المشكلة أو الاقتراح، وسيُفتح تطبيق الإرسال الذي تختاره لتراجع الرسالة قبل الإرسال.", 14, Theme.TXT, false);
        intro.setPadding(0, dp(6), 0, dp(8));
        b.addView(intro);
        final EditText name = edit("", "الاسم", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        final EditText phone = edit("", "رقم الهاتف", InputType.TYPE_CLASS_PHONE);
        final EditText message = edit("", "اكتب رسالتك", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        message.setMinLines(4);
        message.setGravity(Gravity.RIGHT | Gravity.TOP);
        b.addView(label("الاسم")); b.addView(name);
        b.addView(label("رقم الهاتف")); b.addView(phone);
        b.addView(label("الرسالة")); b.addView(message);
        b.addView(label("يُضاف تلقائياً"));
        TextView device = tv(deviceReportInfo(), 13, Theme.MUT, false);
        device.setBackground(rr(Theme.FIELD, 10, Theme.LINE));
        device.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.addView(device);
        TextView pick = pill("إضافة صورة أو صوت أو فيديو", false);
        LinearLayout.LayoutParams pp = lp(-1, -2, 0);
        pp.topMargin = dp(10);
        pick.setOnClickListener(v -> pickReportAttachments());
        b.addView(pick, pp);
        TextView status = tv("لا توجد مرفقات", 12, Theme.MUT, false);
        status.setPadding(dp(4), dp(5), dp(4), dp(2));
        reportAttachmentStatus = status;
        b.addView(status);
        TextView note = tv("البريد يستطيع حمل المرفقات. واتساب يستطيع حملها لكنه قد يطلب اختيار جهة الاتصال. رسالة SMS نص فقط بدون مرفقات.", 12, Theme.WARN_TXT, false);
        note.setPadding(dp(2), dp(4), dp(2), dp(8));
        b.addView(note);
        TextView email = pill("إرسال بالبريد", true);
        TextView whatsapp = pill("إرسال واتساب", false);
        TextView sms = pill("إرسال SMS", false);
        LinearLayout.LayoutParams bp = lp(-1, -2, 0);
        bp.topMargin = dp(6);
        email.setOnClickListener(v -> sendReportEmail(reportBody(name, phone, message)));
        whatsapp.setOnClickListener(v -> sendReportWhatsApp(reportBody(name, phone, message)));
        sms.setOnClickListener(v -> sendReportSms(reportBody(name, phone, message)));
        b.addView(email, new LinearLayout.LayoutParams(bp));
        b.addView(whatsapp, new LinearLayout.LayoutParams(bp));
        b.addView(sms, new LinearLayout.LayoutParams(bp));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(b, new ScrollView.LayoutParams(-1, -2));
        Dialog d = sheet("إرسال تقرير للمطور", "البريد: ahmedphotoshoper@gmail.com\nالهاتف: 01015421255", scroll, true, null, null);
        d.setOnDismissListener(dialog -> { reportAttachmentStatus = null; reportAttachments.clear(); });
    }

    String deviceReportInfo() {
        return "إصدار Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\nموديل الجهاز: " + Build.MANUFACTURER + " " + Build.MODEL;
    }

    String reportBody(EditText name, EditText phone, EditText message) {
        return "الاسم: " + name.getText().toString().trim() + "\n" +
            "رقم الهاتف: " + phone.getText().toString().trim() + "\n\n" +
            "الرسالة:\n" + message.getText().toString().trim() + "\n\n" +
            "معلومات الجهاز تلقائياً:\n" + deviceReportInfo();
    }

    void pickReportAttachments() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "audio/*", "video/*"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_REPORT_ATTACHMENTS);
    }

    void updateReportAttachmentStatus() {
        if (reportAttachmentStatus == null) return;
        if (reportAttachments.isEmpty()) { reportAttachmentStatus.setText("لا توجد مرفقات"); return; }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < reportAttachments.size(); i++) {
            if (i > 0) names.append("، ");
            names.append(nameOf(reportAttachments.get(i)));
        }
        reportAttachmentStatus.setText(reportAttachments.size() + " مرفقات: " + names);
    }

    void sendReportEmail(String body) {
        Intent i;
        if (reportAttachments.isEmpty()) {
            i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:ahmedphotoshoper@gmail.com"));
            i.putExtra(Intent.EXTRA_SUBJECT, "تقرير من تطبيق محرر القنوات");
            i.putExtra(Intent.EXTRA_TEXT, body);
        } else if (reportAttachments.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_EMAIL, new String[]{"ahmedphotoshoper@gmail.com"});
            i.putExtra(Intent.EXTRA_SUBJECT, "تقرير من تطبيق محرر القنوات");
            i.putExtra(Intent.EXTRA_TEXT, body);
            i.putExtra(Intent.EXTRA_STREAM, reportAttachments.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_EMAIL, new String[]{"ahmedphotoshoper@gmail.com"});
            i.putExtra(Intent.EXTRA_SUBJECT, "تقرير من تطبيق محرر القنوات");
            i.putExtra(Intent.EXTRA_TEXT, body);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, reportAttachments);
        }
        if (!reportAttachments.isEmpty()) {
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip = ClipData.newRawUri("مرفقات التقرير", reportAttachments.get(0));
            for (int k = 1; k < reportAttachments.size(); k++) clip.addItem(new ClipData.Item(reportAttachments.get(k)));
            i.setClipData(clip);
            startActivity(Intent.createChooser(i, "إرسال التقرير بالبريد"));
        } else {
            try { startActivity(i); }
            catch (Exception e) { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_EMAIL, new String[]{"ahmedphotoshoper@gmail.com"}).putExtra(Intent.EXTRA_SUBJECT, "تقرير من تطبيق محرر القنوات").putExtra(Intent.EXTRA_TEXT, body), "إرسال التقرير بالبريد")); }
        }
    }

    void sendReportWhatsApp(String body) {
        if (reportAttachments.isEmpty()) {
            String url = "https://wa.me/" + Wa.number("01015421255") + "?text=" + Uri.encode(body);
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
            catch (Exception e) { toast("تعذّر فتح واتساب"); }
            return;
        }
        Intent i = reportAttachments.size() == 1 ? new Intent(Intent.ACTION_SEND) : new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_TEXT, body);
        if (reportAttachments.size() == 1) i.putExtra(Intent.EXTRA_STREAM, reportAttachments.get(0));
        else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, reportAttachments);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clip = ClipData.newRawUri("مرفقات التقرير", reportAttachments.get(0));
        for (int k = 1; k < reportAttachments.size(); k++) clip.addItem(new ClipData.Item(reportAttachments.get(k)));
        i.setClipData(clip);
        try { i.setPackage("com.whatsapp"); startActivity(i); }
        catch (Exception first) {
            try { i.setPackage("com.whatsapp.w4b"); startActivity(i); }
            catch (Exception second) {
                i.setPackage(null);
                try { startActivity(Intent.createChooser(i, "إرسال التقرير بواتساب")); }
                catch (Exception e) { toast("تعذّر فتح واتساب"); }
            }
        }
    }

    void sendReportSms(String body) {
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+201015421255"));
        i.putExtra("sms_body", body);
        try { startActivity(i); }
        catch (Exception e) { toast("تعذّر فتح الرسائل"); }
    }

    View homeFooter() {
        LinearLayout f = vbox();
        f.setGravity(Gravity.CENTER);
        f.setPadding(dp(12), dp(8), dp(12), dp(4));
        TextView made = tv("تم التصميم والبرمجة بواسطة", 12, Theme.MUT, false);
        made.setGravity(Gravity.CENTER);
        f.addView(made);
        TextView name = tv("", 14, Theme.PUR, true);
        Brand.name(name);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(2), 0, dp(1));
        f.addView(name);
        TextView contactLine = tv("", 13, Theme.TXT, true);
        Brand.contact(contactLine);
        contactLine.setTextDirection(View.TEXT_DIRECTION_LTR);
        contactLine.setGravity(Gravity.CENTER);
        f.addView(contactLine);
        TextView rights = tv("© جميع الحقوق محفوظة", 12, Theme.MUT, false);
        rights.setGravity(Gravity.CENTER);
        rights.setPadding(0, dp(3), 0, dp(2));
        f.addView(rights);
        String dNote = RemoteConfig.s("donation.note", "");
        try {
            org.json.JSONObject m = FileUpdate.cachedManifest(this);
            if (m != null) {
                org.json.JSONObject d = m.optJSONObject("donation");
                if (d != null) dNote = d.optString("note", dNote);
            }
        } catch (Exception ignored) {}
        if (!dNote.isEmpty()) {
            TextView gift = tv(dNote, 12, Theme.MUT, false);
            gift.setGravity(Gravity.CENTER);
            gift.setPadding(0, 0, 0, dp(8));
            f.addView(gift);
        }
        String sub = License.statusLine(this);
        if (!sub.isEmpty()) {
            TextView subLine = tv(sub, 13, Theme.GRN, true);
            subLine.setGravity(Gravity.CENTER);
            subLine.setPadding(0, 0, 0, dp(4));
            f.addView(subLine);
        }
        TextView devLine = tv("رقم الجهاز: " + License.deviceB32(this), 12, Theme.MUT, false);
        devLine.setGravity(Gravity.CENTER);
        devLine.setPadding(0, 0, 0, dp(8));
        devLine.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Device", License.deviceB32(this)));
            toast("تم نسخ رقم الجهاز");
        });
        f.addView(devLine);
        TextView act = pill("تفعيل التطبيق", false);
        act.setTextSize(12);
        act.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams ap = lp(-2, -2, 0);
        ap.bottomMargin = dp(6);
        act.setOnClickListener(v -> showActivateDialog());
        f.addView(act, ap);
        TextView policy = pill("سياسة الاستخدام", false);
        policy.setTextSize(13);
        policy.setPadding(dp(14), dp(7), dp(14), dp(7));
        policy.setOnClickListener(v -> showPolicy());
        f.addView(policy);
        TextView report = pill("إرسال تقرير للمطور", true);
        report.setTextSize(14);
        report.setPadding(dp(16), dp(9), dp(16), dp(9));
        report.setOnClickListener(v -> reportSheet());
        LinearLayout.LayoutParams rp = lp(-2, -2, 0);
        rp.topMargin = dp(8);
        f.addView(report, rp);
        return f;
    }

    static final String[] POLICY_LINES = {
        "استخدام التطبيق أو ملفات القنوات استخدامًا خاطئًا يعرّضك للمسؤولية القانونية.",
        "ملفات القنوات والأسماء والشعارات ملك لأصحابها.",
        "التطبيق لا يضمن أن الريسيفر سيقبل الملف الناتج.",
        "عشان التفعيل والدعم، التطبيق بيسجّل اسمك ورقمك ونوع جهازك وموديله وإصدار أندرويد وبلدك (من الشريحة أو لغة الجهاز). البيانات دي بتتخزن عند المطوّر بس ومش بتتبعت لأي حد تاني.",
        "للتعاون أو لإضافة أي شيء، تواصل مع:"
    };

    void showPolicy() {
        homeShown = false;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout outer = vbox();
        outer.setPadding(dp(16), dp(26), dp(16), dp(24));
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(22), dp(20), dp(20));
        box.setBackground(rr(Theme.CARD, 22, Theme.LINE));
        TextView title = tv("سياسة الاستخدام", 24, Theme.TXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(14));
        box.addView(title);
        for (String line : POLICY_LINES) {
            TextView item = tv("• " + line, 16, Theme.TXT, false);
            item.setLineSpacing(dp(3), 1.0f);
            item.setPadding(0, dp(9), 0, dp(9));
            box.addView(item);
        }
        TextView owner = tv("", 16, Theme.PUR, true);
        Brand.name(owner);
        owner.setGravity(Gravity.CENTER);
        owner.setPadding(0, dp(4), 0, dp(2));
        box.addView(owner);
        LinearLayout contact = hbox();
        contact.setGravity(Gravity.CENTER);
        contact.setPadding(0, dp(8), 0, dp(4));
        WaIcon wa = new WaIcon(this);
        wa.setOnClickListener(v -> whatsappChoices());
        contact.addView(wa, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView number = tv("", 17, Theme.PUR, true);
        Brand.contact(number);
        number.setTextDirection(View.TEXT_DIRECTION_LTR);
        number.setPadding(dp(14), 0, dp(14), 0);
        contact.addView(number);
        PhoneIcon call = new PhoneIcon(this);
        call.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:01015421255"))); }
            catch (Exception e) { toast("تعذّر فتح الاتصال"); }
        });
        contact.addView(call, new LinearLayout.LayoutParams(dp(44), dp(44)));
        box.addView(contact);
        TextView back = pill("رجوع للرئيسية", true);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> showHome());
        LinearLayout.LayoutParams bp = lp(-1, -2, 0);
        bp.topMargin = dp(14);
        box.addView(back, bp);
        outer.addView(box);
        sv.addView(outer);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    void showGxNames(GxNames gx) {
        gxWork=gx;
        LinearLayout box=vbox();box.setPadding(dp(16),dp(20),dp(16),dp(10));
        box.addView(tv("جي إكس: تعديل أسماء محدود",22,Theme.TXT,true));
        box.addView(tv("اضغط القناة لتغيير الاسم بنفس طوله فقط. لا حذف أو ترتيب. الحفظ لملف جديد، وقبول الريسيفر غير مجرّب.",14,Theme.RED,true));
        TextView counts=tv("تلفزيون: "+gx.tv.size()+" | راديو: "+gx.radio.size(),14,Theme.MUT,false);box.addView(counts);
        EditText find=edit("","ابحث عن قناة",InputType.TYPE_CLASS_TEXT);box.addView(find);
        ListView view=new ListView(this);List<String> all=new ArrayList<>();
        for(int i=0;i<gx.tv.size();i++)all.add((i+1)+". "+gx.tv.get(i));
        for(int i=0;i<gx.radio.size();i++)all.add("راديو "+(i+1)+". "+gx.radio.get(i));
        ArrayAdapter<String> names=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(all));view.setAdapter(names);
        find.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int before,int count){names.getFilter().filter(s);}
            public void afterTextChanged(Editable e){}
        });
        view.setOnItemClickListener((parent,v,position,id)->{
            int index=all.indexOf(names.getItem(position));if(index<0)return;
            String current=index<gx.tv.size()?gx.tv.get(index):gx.radio.get(index-gx.tv.size());
            EditText input=edit(current,"الاسم الجديد",InputType.TYPE_CLASS_TEXT);
            new Dlg(this).setTitle("نفس طول الاسم القديم فقط")
                .setMessage("الحد الدقيق: "+gx.capacity(index)+" بايت. الأسماء الإنجليزية تبقى إنجليزية. لن نقطع الاسم أو نغير باقي بيانات القناة.")
                .setView(input).setPositiveButton("تطبيق",(dialog,which)->{
                    try{gx.rename(index,input.getText().toString());showGxNames(gx);}catch(Exception error){toast(error.getMessage());}
                }).setNegativeButton("إلغاء",null).show();
        });
        box.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        TextView save=pill("حفظ كملف جديد",true);save.setOnClickListener(v->{
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_TITLE,"edited_"+gxFileName);startActivityForResult(intent,REQ_GX_SAVE);
        });box.addView(save);
        TextView lib=pill("حفظ نسخة في ملفاتي",false);lib.setOnClickListener(v->saveGxLibraryPrompt());box.addView(lib);
        TextView back=pill("رجوع للبداية",false);back.setOnClickListener(v->showHome());box.addView(back);
        root.removeAllViews();root.addView(box,new FrameLayout.LayoutParams(-1,-1));homeShown=false;
    }

    String inspectReport(byte[] raw,String name) {
        Family.Info info=Family.find(getAssets(),raw);
        String family="العائلة: غير معروفة";
        if(info!=null&&!info.family.isEmpty())family="العائلة: "+info.family;
        StringBuilder report=new StringBuilder(Detect.report(raw,name)).append("\n\n").append(family).append("\nما بقدر أعرف الموديل من الملف");
        if(info!=null&&!info.source.isEmpty())report.append("\nاسم العينة: ").append(info.source);
        if(info!=null&&!info.guide.isEmpty())report.append("\nأمثلة من الدليل: ").append(info.guide);
        return report.toString();
    }

    void guideLine(LinearLayout box,String text) {
        boolean latin=text.matches(".*[A-Za-z].*");
        TextView row=tv(text,15,Theme.TXT,false);
        row.setTextDirection(latin?View.TEXT_DIRECTION_LTR:View.TEXT_DIRECTION_RTL);
        row.setLayoutDirection(latin?View.LAYOUT_DIRECTION_LTR:View.LAYOUT_DIRECTION_RTL);
        row.setGravity(latin?Gravity.LEFT:Gravity.RIGHT);
        row.setPadding(dp(8),dp(8),dp(8),dp(8));box.addView(row);
    }

    void guideParts(LinearLayout box,String text) {
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9 /_.+\\-]*").matcher(text);
        int from=0;
        while(m.find()) {
            String ar=text.substring(from,m.start()).trim();if(!ar.isEmpty()&&!ar.equals("."))guideLine(box,ar);
            String en=m.group().trim();if(en.endsWith("."))en=en.substring(0,en.length()-1);guideLine(box,en);from=m.end();
        }
        String rest=text.substring(from).trim();if(!rest.isEmpty()&&!rest.equals("."))guideLine(box,rest);
    }

    void pullGuide() {
        LinearLayout b=vbox();b.setPadding(dp(16),0,dp(16),dp(16));
        String[] lines={
            "ابدأ بنسخة قنوات من ريسيفرك.",
            "لا تختَر تحديث السوفت أو نسخة الفلاش الكامل.",
            "احتفظ بالنسخة الأصلية خارج التطبيق.",
            "هذه إرشادات عامة، وليست خطوات مؤكدة لكل موديل.",
            "قبل السحب",
            "تأكد من موديل الجهاز وإصدار السوفت.",
            "راجع دليل جهازك لخيار تصدير القنوات إلى الفلاشة.",
            "USB",
            "أسماء القوائم تختلف من جهاز لآخر.",
            "إذا لم تجد خيار القنوات، لا تختَر الفلاش الكامل عشوائياً.",
            "صن بلص",
            "Sunplus",
            "اسم الملف المذكور في الدليل:",
            "db.bin",
            "التطبيق يفحص محتوى الملف، وليس الاسم فقط.",
            "db15",
            "بعض نسخ الملفات غير مدعومة.",
            "مونتاج",
            "Montage",
            "اسم الملف المذكور في الدليل:",
            "user_db.bin",
            "الحروف المذكورة في معلومات الجهاز:",
            "HSP133",
            "هذه قرائن من الدليل، وليست تأكيداً للتوافق.",
            "ملفات مونتاج غير مدعومة حالياً.",
            "جي إكس",
            "GX",
            "لدينا عينات ملفات قنوات:",
            "SDX",
            "واسم نسخة كاملة من الجهاز:",
            "dump_all.bin",
            "لا تتعامل مع الفلاش الكامل كأنه قنوات فقط.",
            "الدليل يذكر وضع القنوات:",
            "USER",
            "ويحذر من الوضع الكامل:",
            "ALL",
            "تحقق من معنى الوضع في دليل موديلك.",
            "اختيار وضع القنوات لا يضمن الأمان.",
            "علي",
            "ALi",
            "ALL_HD",
            "أسماء وصيغ مذكورة في الدليل:",
            "ABS",
            "Channel.bin",
            "الاسم وحده لا يثبت النوع.",
            "الفلاش الكامل قد يحتوي أشياء غير القنوات.",
            "هذه الملفات غير مدعومة حالياً.",
            "نوفاتك",
            "Novatek",
            "صيغ مذكورة في الدليل:",
            "DBN",
            "SSU",
            "SDX",
            "الامتداد لا يكفي لمعرفة المعالج.",
            "الامتداد الأخير موجود أيضاً في عينات جي إكس.",
            "ملفات نوفاتك غير مدعومة حالياً.",
            "عائلات صن بلص الخاصة",
            "الدليل المرسل يذكر أن الأجهزة التالية تحتاج ملفات خاصة:",
            "ستارلينك الأزرق",
            "Starlink 999 Plus",
            "Zsat 9900 HD Mini",
            "Bluestar 7070 HD",
            "Media Star 9191Q",
            "Media Box 9090Q",
            "هذه ليست قائمة كاملة أو توافقاً مثبتاً.",
            "قبل إرجاع الملف",
            "الفني يتحقق من الموديل والملف وطريقة التحميل.",
            "لا تستخدم وضع الكل أو تحديث السوفت لإرجاع قنوات اعتماداً على هذا الدليل.",
            "الملف الخاطئ قد يُرفض أو يسبب خللاً.",
            "لا يوجد ضمان أن ملف القنوات لن يعطل الجهاز.",
            "داخل التطبيق",
            "استخدم زر افحص نوع الملف.",
            "الفحص قراءة فقط، ولا يغير الملف.",
            "الحفظ يكون في ملف جديد.",
            "هذا لا يعني أن الريسيفر سيقبله."
        };
        for(String line:lines)guideLine(b,line);
        ScrollView scroll=new ScrollView(this);scroll.addView(b);
        sheet("كيف أسحب ملف القنوات؟","إرشادات عامة، راجع دليل موديلك أولاً",scroll,true,null,null);
    }

    void receiverGuide() {
        LinearLayout b=vbox();b.setPadding(dp(16),0,dp(16),dp(12));
        String[] steps={
            "1. فانيلا القديم والشعبي: HSP V2.",
            "2. فانيلا الجديد: HSP V1.",
            "3. الشعبي ذو المنيو الرمادي 702 و704: Gray Menu V1.",
            "4. باور ستار وأوميجا والأشباه: PUB/EVB Blue Menu V1.",
            "5. باور ستار وأوميجا والأشباه: PUB/EVB V2.",
            "6. داكي العادي 1506 و1507 و2507: DK/OTP V1.",
            "7. داكي: DK/OTP V2.",
            "8. داكي مالتي ستريم 2517 وستارنت G-Force و9000 الأبيض: DK/OTP V3.",
            "9. ستارنت X5 والأشباه: PUB/EVB Blue Menu V1.",
            "10. مالتي ستريم 1: DK/OTP Multistream V1.",
            "11. مالتي ستريم 2: DK/OTP Multistream V2.",
            "12. مالتي ستريم 3: DK/OTP Multistream V3."
        };
        for(String text:steps){guideParts(b,text);}
        b.addView(label("عينات الفحص المعروفة"));
        String[] samples={
            "HSP V1 / V2 / V3: فانيلا.",
            "PUB/EVB Blue Menu V1: رويال 999 وستارنت X5 والأشباه.",
            "PUB/EVB Blue Menu V2: أوميجا كلاسيك وباور ستار.",
            "PUB V2: ملف من المستخدم.",
            "PUB EVB V1: ستارنت X5 والأشباه.",
            "DK/OTP V1: داكي العادي.",
            "DK V2: ملف من المستخدم.",
            "DK/OTP V3 وMultistream 1/2/3: داكي ومالتي ستريم.",
            "Combo 8M: كومبو 8M."
        };
        for(String text:samples){guideParts(b,text);}
        b.addView(label("أمثلة على شاشة المعلومات"));

        String[] examples={
            "H/W: HSP06TV1S8\nS/W: 206 7601+5370",
            "H/W: dvbs-1506g-V1.0-OTP\nS/W: SCC V6.03.05",
            "H/W: dvbs-1506t-V1.0-OTP\nS/W: SGC1 V8.10.00",
            "H/W: dvbs-1506t-V1.0-AG OTP\nS/W: SCB2 V8.00.16",
            "H/W: dvbs-1506g-V1.0-OTP\nS/W: SCR1 V6.00.13",
            "H/W: dvbs-1506tv-V1.0-OTP-S0\nS/W: SVY1 V10.07.14-2\nPlatform: 1506TV"
        };
        for(String text:examples){
            TextView ex=tv(text,13,Theme.TXT,false);ex.setTextDirection(View.TEXT_DIRECTION_LTR);ex.setGravity(Gravity.LEFT);ex.setPadding(dp(10),dp(12),dp(10),dp(4));b.addView(ex);
            if(text.startsWith("H/W: HSP06TV1S8")) {
                guideLine(b,"فانيلا");guideLine(b,"HSP");
            } else if(text.startsWith("H/W: dvbs-1506g-") || text.startsWith("H/W: dvbs-1506t-") || text.startsWith("H/W: dvbs-1506tv-")) {
                guideLine(b,"داكي 1506");
            } else guideLine(b,"صن بلص");
        }
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(true);scroll.addView(b);
        sheet("كيف أعرف نوع ريسيفري","دليل العائلات",scroll,true,null,null);
    }

    String cleanStarterText(String text) {
        return text.replace("ـ", "").replaceAll("\\s+", " ").trim();
    }

    String starterGroupTitle(String folder) {
        String f=cleanStarterText(folder);
        if(f.startsWith("CHMax"))return "CHMax | Qmax وSalik وAli/GX";
        if(f.startsWith("توين"))return "توين";
        if(f.startsWith("ملفات إضافية | "))return f.substring("ملفات إضافية | ".length());
        if(f.equals("داكي | ملفات مسيحية"))return "داكي مسيحي";
        if(f.contains("HSP_V3_2517_EG"))return "فانيلا | HSP V3 EG";
        if(f.contains("HSP_V3_2517_JD"))return "فانيلا | HSP V3 JD";
        if(f.contains("COMBO_Vanilla_HSP07L"))return "فانيلا كومبو | HSP07L";
        if(f.contains("فانيلا انجليزى"))return "فانيلا إنجليزي | HSP V1 / V2";
        if(f.contains("فانيلا عربى"))return "فانيلا عربي | HSP V1 / V2";
        if(f.contains("90%"))return "عربي";
        if(f.contains("LED_128"))return "نت 128 وH6 MINI | NET 1TN LED 128";
        if(f.contains("LED_256"))return "نت 256 | NET 1TN LED 256";
        if(f.contains("كومبو 8M"))return "كومبو | Combo 8M";
        if(f.contains("كومبو 4M"))return "كومبو | Combo 4M";
        for(int i=1;i<=4;i++)if(f.contains("فرجن "+i))return "مالتي ستريم | Multistream "+i;
        if(f.contains("اوميجا"))return "أوميجا وباور ستار | BlueMenu V2";
        if(f.contains("رويال"))return "رويال 999 وستارنت X5 | NET 1TN LED1 64";
        if(f.contains("سيجا"))return "ستارنت سيجا | Siga";
        if(f.contains("معكوس"))return "صن بلص معكوس القطبية | db15";
        if(f.contains("داكى"))return "صن بلص داكي | DAKI";
        return f.substring(f.lastIndexOf('/')+1);
    }

    /** File browser: bundled files grouped by folder, plus files added on the server. Pull down to reload. */
    void starterSheet() {
        LinearLayout b=vbox();b.setPadding(dp(16),0,dp(16),dp(12));
        TextView warn=tv("اختَر الملف المطابق للريسيفر، وليس المعالج فقط. قبول الملفات على الجهاز غير مجرّب. نفتح نسخة للعمل، والحفظ في ملف جديد. اسحب لأسفل من نص الشاشة لتحديث القائمة.",14,Theme.WARN_TXT,false);
        warn.setPadding(0,dp(8),0,dp(12));b.addView(warn);
        final EditText search=new EditText(this);
        search.setHint("بحث بنوع الريسيفر");
        search.setSingleLine(true);
        search.setBackground(rr(Theme.CARD,12,Theme.LINE));
        search.setPadding(dp(12),dp(10),dp(12),dp(10));
        b.addView(search);
        final LinearLayout rows=vbox();
        b.addView(rows);
        final List<org.json.JSONObject> bundled=new ArrayList<>();
        try(InputStream in=getAssets().open("starters/index.json")) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            org.json.JSONArray entries=new org.json.JSONArray(bytes.toString("UTF-8"));
            for(int i=0;i<entries.length();i++)bundled.add(entries.getJSONObject(i));
        }catch(Exception e){rows.addView(tv("تعذر تحميل فهرس الملفات",14,Theme.RED,true));}
        int binCount=0,dbCount=0,chlCount=0;
        for(org.json.JSONObject e:bundled) {
            String a=e.optString("asset","");
            if(a.endsWith(".chl"))chlCount++;else if(a.endsWith(".db"))dbCount++;else binCount++;
        }
        String sub="اختر من "+binCount+" ملف صن بلص و"+dbCount+" ملفات توين"+(chlCount>0?" و"+chlCount+" ملفات CHMax":"");
        TextView pending=tv("GX • HiSilicon: ملفات جاهزة قريباً",13,Theme.MUT,false);right(pending);pending.setPadding(0,dp(20),0,dp(16));b.addView(pending);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);scroll.setScrollbarFadingEnabled(false);scroll.addView(b,new ScrollView.LayoutParams(-1,-2));
        final PullRefresh pull=new PullRefresh(this);
        pull.setContent(scroll);
        FrameLayout scrollFrame=new FrameLayout(this);
        scrollFrame.addView(pull,new FrameLayout.LayoutParams(-1,-1));
        scrollTopButton(scrollFrame,scroll);
        final Dialog dialog=sheet("ابدأ بملف جاهز",sub,scrollFrame,true,null,null);
        final Runnable fill=()->fillStarterBrowser(rows,dialog,bundled,search.getText().toString());
        fill.run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after){ }
            public void onTextChanged(CharSequence s,int start,int before,int count){ }
            public void afterTextChanged(Editable e){ fill.run(); }
        });
        pull.setOnRefreshListener(done->new Thread(()->{
            final boolean ok=Starters.refreshNow(MainActivity.this);
            runOnUiThread(()->{
                fill.run();
                done.run();
                if(!ok)toast("تعذر تحديث القائمة من السيرفر، القائمة المحفوظة ظاهرة.");
            });
        },"refresh-starters").start());
    }

    /** One row per file: server files first, then the bundled ones grouped by folder. Rebuilt on refresh and on search. */
    void fillStarterBrowser(LinearLayout rows,final Dialog dialog,List<org.json.JSONObject> bundled,String q) {
        rows.removeAllViews();
        String query=q==null?"":q.trim().toLowerCase();
        List<org.json.JSONObject> server=new ArrayList<>();
        try {
            org.json.JSONArray srv=Starters.entries();
            for(int i=0;i<srv.length();i++) {
                org.json.JSONObject e=srv.getJSONObject(i);
                if(!e.optString("url","").isEmpty()&&!e.optString("name","").isEmpty())server.add(e);
            }
        }catch(Throwable ignored){ }
        if(!server.isEmpty()) {
            LinearLayout g=vbox();
            View line=new View(this);line.setBackgroundColor(Theme.LINE);
            LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,dp(1));gap.topMargin=dp(14);gap.bottomMargin=dp(14);g.addView(line,gap);
            TextView h=tv("من السيرفر • "+server.size()+" ملفات",15,Theme.TXT,true);right(h);g.addView(h);
            int shownRows=0;
            for(org.json.JSONObject e:server) {
                final org.json.JSONObject item=e;
                String nm=cleanStarterText(e.optString("name",""));
                if(!query.isEmpty()&&!nm.toLowerCase().contains(query))continue;
                int ch=e.optInt("channels",0);
                LinearLayout row=vbox();row.setPadding(0,dp(10),0,dp(10));
                TextView file=tv(ch>0?nm+"  •  "+ch+" قناة":nm,14,Theme.PUR,true);right(file);row.addView(file);
                View.OnClickListener click=v->openServerStarter(item,nm,dialog);
                row.setOnClickListener(click);file.setOnClickListener(click);
                g.addView(row);shownRows++;
            }
            if(shownRows>0)rows.addView(g);
        }
        Map<String,List<org.json.JSONObject>> groups=new LinkedHashMap<>();
        for(org.json.JSONObject e:bundled) {
            String folder=starterGroupTitle(e.optString("folder",""));
            if(!groups.containsKey(folder))groups.put(folder,new ArrayList<>());
            groups.get(folder).add(e);
        }
        for(Map.Entry<String,List<org.json.JSONObject>> group:groups.entrySet()) {
            List<View> rowViews=new ArrayList<>();
            StringBuilder searchable=new StringBuilder(group.getKey());
            for(org.json.JSONObject item:group.getValue()) {
                String name=item.optString("name","");String shown=cleanStarterText(name);
                LinearLayout row=vbox();row.setPadding(0,dp(10),0,dp(10));
                TextView file=tv(shown,14,Theme.PUR,true);right(file);row.addView(file);
                if(!shown.equals(name)) {
                    TextView original=tv("اسم المصدر: "+name,11,Theme.MUT,false);right(original);original.setPadding(0,dp(3),0,0);row.addView(original);
                }
                String itemDate=manifestDate(item.optString("asset",""));
                if(recentDate(itemDate))addNewBadge(row,itemDate);
                final String asset=item.optString("asset","");
                View.OnClickListener click=v->openStarter(asset,name,dialog);
                row.setOnClickListener(click);file.setOnClickListener(click);
                rowViews.add(row);
                searchable.append(' ').append(item.optString("folder")).append(' ').append(shown).append(' ').append(item.optString("family"));
            }
            if(!query.isEmpty()&&!searchable.toString().toLowerCase().contains(query))continue;
            LinearLayout groupBox=vbox();
            View line=new View(this);line.setBackgroundColor(Theme.LINE);
            LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,dp(1));gap.topMargin=dp(14);gap.bottomMargin=dp(14);groupBox.addView(line,gap);
            TextView heading=tv(group.getKey()+" • "+group.getValue().size()+" ملفات",15,Theme.TXT,true);
            right(heading);groupBox.addView(heading);
            for(View rv:rowViews)groupBox.addView(rv);
            rows.addView(groupBox);
        }
        if(rows.getChildCount()==0) {
            TextView none=tv("مفيش ملفات مطابقة.",14,Theme.MUT,false);right(none);rows.addView(none);
        }
    }

    /** A file added on the server: download it once, then open it like any bundled file. */
    void openServerStarter(final org.json.JSONObject e,final String name,final Dialog dialog) {
        // the download must not run on the UI thread: Android throws NetworkOnMainThreadException there
        toast("جاري تنزيل "+name+"…");
        new Thread(()->{
            final byte[] bytes=Starters.bytes(MainActivity.this,e);
            final String why=Starters.lastError;
            runOnUiThread(()->{
                if(bytes==null||bytes.length==0){
                    toast("تعذر تنزيل الملف من السيرفر. جرّب تاني."+(why.isEmpty()?"":" ("+why+")"));
                    return;
                }
                openStarterBytes(bytes,name,dialog);
            });
        },"starter-dl").start();
    }

    void smartTvSheet(final String brand) {
        final boolean lg = "lg".equals(brand);
        LinearLayout b = vbox(); b.setPadding(dp(16), 0, dp(16), dp(12));
        TextView warn = tv(lg ? "اختر موديل LG ثم النسخة المناسبة. القبول على الشاشة غير مجرّب، والحفظ يكون بملف جديد." : "اختر ملف Samsung المناسب. القبول على الشاشة غير مجرّب، والحفظ يكون بملف جديد.", 14, Theme.WARN_TXT, false);
        warn.setPadding(0, dp(8), 0, dp(12)); b.addView(warn);
        EditText search = new EditText(this); search.setHint("بحث بالموديل أو اسم الملف"); search.setSingleLine(true); search.setBackground(rr(Theme.CARD,12,Theme.LINE)); search.setPadding(dp(12),dp(10),dp(12),dp(10)); b.addView(search);
        final List<TextView> links = new ArrayList<>(); final List<String[]> targets = new ArrayList<>();
        final List<LinearLayout> groupBoxes = new ArrayList<>(); final List<String> groupSearch = new ArrayList<>();
        try(InputStream in=getAssets().open("smarttv/index.json")) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            org.json.JSONArray entries=new org.json.JSONArray(bytes.toString("UTF-8"));
            Map<String,List<org.json.JSONObject>> groups=new LinkedHashMap<>();
            for(int i=0;i<entries.length();i++) {
                org.json.JSONObject e=entries.getJSONObject(i);
                if(!brand.equals(e.optString("brand")))continue;
                String folder=e.optString("folder");
                if(!groups.containsKey(folder))groups.put(folder,new ArrayList<>());groups.get(folder).add(e);
            }
            for(Map.Entry<String,List<org.json.JSONObject>> group:groups.entrySet()) {
                LinearLayout groupBox=vbox(); View line=new View(this);line.setBackgroundColor(Theme.LINE);
                LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,dp(1));gap.topMargin=dp(14);gap.bottomMargin=dp(10);groupBox.addView(line,gap);
                groupBox.addView(tv(group.getKey()+" • "+group.getValue().size()+" ملفات",15,Theme.TXT,true));
                StringBuilder searchable=new StringBuilder(group.getKey());
                for(org.json.JSONObject item:group.getValue()) {
                    String variant=item.optString("variant");String name=item.optString("name");
                    LinearLayout row=vbox();row.setPadding(0,dp(10),0,dp(10));
                    TextView file=tv((variant.isEmpty()?"":variant+" • ")+name,14,Theme.PUR,true);row.addView(file);
                    String itemDate=manifestDate(item.getString("asset"));if(recentDate(itemDate))addNewBadge(row,itemDate);
                    groupBox.addView(row);links.add(file);targets.add(new String[]{item.getString("asset"),name});
                    searchable.append(' ').append(group.getKey()).append(' ').append(variant).append(' ').append(name).append(' ').append(item.optString("family"));
                }
                groupBoxes.add(groupBox);groupSearch.add(searchable.toString().toLowerCase());b.addView(groupBox);
            }
        }catch(Exception e){b.addView(tv("تعذر تحميل فهرس الشاشات",14,Theme.RED,true));}
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after){ }
            public void onTextChanged(CharSequence s,int start,int before,int count){ }
            public void afterTextChanged(Editable e) { String q=e.toString().trim().toLowerCase(); for(int i=0;i<groupBoxes.size();i++)groupBoxes.get(i).setVisibility(q.isEmpty()||groupSearch.get(i).contains(q)?View.VISIBLE:View.GONE); }
        });
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);scroll.setScrollbarFadingEnabled(false);scroll.addView(b,new ScrollView.LayoutParams(-1,-2));
        final Dialog dialog=sheet(lg?"LG":"Samsung",lg?"ملفات GlobalClone00001.TLL مجمعة بالموديل":"ملفات Channel_list_T مجمعة بالموديل",scroll,true,null,null);
        for(int i=0;i<links.size();i++) { final String[] target=targets.get(i);View.OnClickListener click=v->openStarter(target[0],target[1],dialog); TextView link=links.get(i);link.setOnClickListener(click);((View)link.getParent()).setOnClickListener(click); }
    }

    volatile boolean updating = false;

    /** What is new on this device: the lines to show and how many files there are in total. */
    static class NewList {
        int total;
        /** Each row is {receiver name, "عربي • إسلامي • نايل سات · 2026/12/04"}. */
        java.util.List<String[]> rows = new java.util.ArrayList<>();
    }

    /** Receiver files that are new here, newest date first, as "receiver — language/sat — date". */
    NewList rcvNewList(org.json.JSONObject idx, RcvSync.Diff d, int max) {
        NewList out = new NewList();
        if (idx == null || d == null) return out;
        java.util.List<String[]> tmp = new java.util.ArrayList<>();
        for (java.util.Iterator<String> it = idx.keys(); it.hasNext(); ) {
            String rid = it.next();
            org.json.JSONObject rr = idx.optJSONObject(rid);
            org.json.JSONArray fs = rr == null ? null : rr.optJSONArray("files");
            for (int i = 0; fs != null && i < fs.length(); i++) {
                org.json.JSONObject f = fs.optJSONObject(i);
                if (f == null) continue;
                if (!d.newIds.contains(rid + ":" + f.optString("id") + ":" + f.optString("sha"))) continue;
                String date = f.optString("d");
                tmp.add(new String[]{date, rr.optString("name"), rcvLabel(f) + " · " + date});
            }
        }
        java.util.Collections.sort(tmp, (a, b) -> b[0].compareTo(a[0]));
        out.total = tmp.size();
        for (int i = 0; i < tmp.size() && i < max; i++) out.rows.add(new String[]{tmp.get(i)[1], tmp.get(i)[2]});
        return out;
    }

    /** "تم التحديث" dialog that says what arrived, not only how many. Scrolls when it is long. */
    /** What changed in this release, listed at the top of the "تم التحديث" dialog. */
    static final String[] WHATS_NEW_BUILTIN = {
        "\uD83D\uDD01 المحوّل بقى اسمه CONVERT — حوّل أي صيغة لأي صيغة",
        "\uD83D\uDCBE قراءة دمب الفلاش (4 ميجا) وتحويله لملف db15 عادي",
        "\uD83D\uDEF0 ضبط الطبق — اختار القمر ومكانك وهيقولك اتجاه الطبق وزاوية ميله",
        "\uD83D\uDCE1 ملفات قنوات جديدة: سيناتور 9900 Max، رويال 888 Extra",
        "\uD83E\uDDE9 كل عناوين الشاشة الرئيسية بتتحدث من السيرفر من غير نسخة جديدة",
        "\uD83D\uDD14 تنبيه أول ما ينزل ملف قنوات جديد"
    };

    /** Live copy: replaced by config.json when it carries "update.lines". */
    static String[] WHATS_NEW = WHATS_NEW_BUILTIN;
    /** Home tiles: order and visibility from config.json, built-in when absent. */
    static String[] HIDDEN_TILES = new String[0];
    static String UPDATE_CTA = "قم بالتحديث الآن للاستفادة";
    static String UPDATE_TITLE_TPL = "ما الجديد في النسخة V.{version} \u2728";
    static String NOTIFY_TITLE_TPL = "اشعار بالجديد V.{version} \u2728";
    static String NOTIFY_HEAD = "اشعار بالجديد";
    /** Block an install below min_version. His answer: keep blocking. Config can change it later. */
    static boolean FORCE_UPDATE = true;

    /** Server-side content, validated per key by RemoteConfig; a bad value keeps the built-in. */
    /**
     * Home text that can be changed from config.json (home.texts.<card>.<field>) without a new APK.
     * The built-in text is the fallback, and every value is length-capped so a long server string cannot break the layout.
     */
    static String ht(String card, String field, String fb) {
        String v = RemoteConfig.s("home.texts." + card + "." + field, null);
        if (v == null) return fb;
        v = v.trim();
        if (v.isEmpty()) return fb;
        int max = "icon".equals(field) ? 10 : "title".equals(field) ? 40 : 60;
        return v.length() > max ? v.substring(0, max) : v;
    }

    /** True when home.hidden contains this extra card (merge, convert, dish). */
    static boolean hiddenCard(String id) {
        for (String h : HIDDEN_TILES) if (h.equals(id)) return true;
        return false;
    }

    static void applyRemote(org.json.JSONObject c) {
        if (c == null) return;
        WHATS_NEW = RemoteConfig.arr("update.lines", WHATS_NEW_BUILTIN);
        HOME_ORDER = RemoteConfig.arr("home.order", HOME_ORDER_BUILTIN);
        HIDDEN_TILES = RemoteConfig.arr("home.hidden", new String[0]);
        UPDATE_CTA = RemoteConfig.s("update.cta", UPDATE_CTA);
        UPDATE_TITLE_TPL = RemoteConfig.s("update.title", UPDATE_TITLE_TPL);
        NOTIFY_TITLE_TPL = RemoteConfig.s("notify.title", NOTIFY_TITLE_TPL);
        NOTIFY_HEAD = RemoteConfig.s("notify.head", NOTIFY_HEAD);
        FORCE_UPDATE = RemoteConfig.b("update.force_update", FORCE_UPDATE);
    }

    /** Installed versionCode, for the "ما الجديد" dialog title. */
    int appVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception e) { return 0; }
    }

    void showUpdated(String counts, NewList nl, java.util.List<String> assets) {
        LinearLayout body = vbox();
        body.setPadding(dp(22), 0, dp(22), dp(4));
        for (int i = 0; i < WHATS_NEW.length; i++) {
            TextView li = tv(WHATS_NEW[i], 12, Theme.TXT, false);
            li.setPadding(0, dp(2), 0, dp(2));
            body.addView(li);
        }
        TextView go = tv(UPDATE_CTA, 13, Theme.PUR, true);
        go.setPadding(0, dp(8), 0, dp(2));
        body.addView(go);
        if (counts != null && !counts.isEmpty()) {
            TextView c = tv(counts, 14, Theme.TXT, true);
            c.setPadding(0, 0, 0, dp(4));
            body.addView(c);
        }
        if (nl != null && !nl.rows.isEmpty()) {
            TextView h = tv("الجديد:", 13, Theme.MUT, true);
            h.setPadding(0, dp(8), 0, dp(2));
            body.addView(h);
            for (String[] row : nl.rows) {
                TextView nm = tv(row[0], 13, Theme.TXT, true);
                nm.setPadding(0, dp(5), 0, 0);
                body.addView(nm);
                TextView meta = tv(row[1], 12, Theme.MUT, false);
                meta.setPadding(0, dp(1), 0, dp(3));
                body.addView(meta);
            }
            if (nl.total > nl.rows.size()) {
                TextView more = tv("و " + (nl.total - nl.rows.size()) + " ملفات أخرى", 12, Theme.MUT, true);
                more.setPadding(0, dp(2), 0, dp(2));
                body.addView(more);
            }
            TextView hint = tv("افتح قسم ملفات الريسيفرات علشان تنزّلها.", 12, Theme.MUT, false);
            hint.setPadding(0, dp(6), 0, 0);
            body.addView(hint);
        }
        if (assets != null && !assets.isEmpty()) {
            TextView h = tv("ملفات جوّه التطبيق:", 13, Theme.MUT, true);
            h.setPadding(0, dp(10), 0, dp(2));
            body.addView(h);
            int shown = Math.min(6, assets.size());
            for (int i = 0; i < shown; i++) {
                TextView row = tv("• " + assets.get(i), 13, Theme.TXT, false);
                row.setPadding(0, dp(4), 0, dp(4));
                body.addView(row);
            }
            if (assets.size() > shown) body.addView(tv("و " + (assets.size() - shown) + " ملفات أخرى", 12, Theme.MUT, true));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        new Dlg(this).setTitle(UPDATE_TITLE_TPL.replace("{version}", String.valueOf(appVersionCode()))).setView(sv).setPositiveButton("حسناً", null).show();
    }

    void updateFiles() {
        if (updating) return;
        updating = true;
        final android.app.AlertDialog progress = new Dlg(this).setTitle("تحديث ملفات القنوات").setMessage("بنبحث عن ملفات جديدة...").show();
        Thread t = new Thread(() -> {
            final FileUpdate.Result r = FileUpdate.check(this);
            String rxs = "";
            NewList nl = new NewList();
            try {
                org.json.JSONObject ridx = RcvSync.fetch(this);
                if (ridx != null) {
                    RcvSync.Diff rd = RcvSync.diff(this, ridx);
                    nl = rcvNewList(ridx, rd, 5);
                    RcvSync.commit(this, rd);
                    rxs = RcvSync.summary(rd);
                }
            } catch (Exception ignored) { }
            final String rx = rxs;
            final NewList fnl = nl;
            runOnUiThread(() -> {
                updating = false;
                progress.dismiss();
                if (r.offline) new Dlg(this).setMessage("تعذّر الاتصال. تأكد من الإنترنت ثم حاول مرة أخرى.").setPositiveButton("حسناً", null).show();
                else if (!r.ok) new Dlg(this).setMessage("تعذّر التحديث: " + r.error).setPositiveButton("حسناً", null).show();
                else if (r.updated.isEmpty() && fnl.total == 0) new Dlg(this).setMessage("كل الملفات محدّثة، لا يوجد جديد.").setPositiveButton("حسناً", null).show();
                else showUpdated(rx, fnl, r.updated);
            });
        }, "file-update");
        t.setDaemon(true);
        t.start();
    }

    boolean openStarter(String asset,String name,Dialog dialog) {
        try(InputStream in=FileUpdate.open(this,asset)) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1)out.write(buf,0,n);
            return openStarterBytes(out.toByteArray(),name,dialog);
        }catch(Exception e){toast("تعذر فتح الملف الجاهز: "+e.getMessage());return false;}
    }

    boolean openStarterBytes(byte[] bytes,String name,Dialog dialog) {
        try {
            if(Tll.looksLike(bytes)){
                Proxy.bump(this, "open.lgtv");
                java.io.File work=new java.io.File(getCacheDir(),"tll_work.TLL");
                try(FileOutputStream stream=new FileOutputStream(work)){stream.write(bytes);}
                Intent intent=new Intent(this,TwinActivity.class);intent.putExtra("path",work.getPath());intent.putExtra("name",name);
                dialog.dismiss();startActivity(intent);return true;
            }
            if(SamsungZip.looksLike(bytes)){
                Proxy.bump(this, "open.samsungtv");
                java.io.File work=new java.io.File(getCacheDir(),"samsung_work.zip");
                try(FileOutputStream stream=new FileOutputStream(work)){stream.write(bytes);}
                Intent intent=new Intent(this,TwinActivity.class);intent.putExtra("path",work.getPath());intent.putExtra("name",name);
                dialog.dismiss();startActivity(intent);return true;
            }
            if(Chmax.looksLike(bytes)){
                Proxy.bump(this, "open.chmax");
                java.io.File work=new java.io.File(getCacheDir(),"chmax_work.chl");
                try(FileOutputStream stream=new FileOutputStream(work)){stream.write(bytes);}
                Intent intent=new Intent(this,TwinActivity.class);intent.putExtra("path",work.getPath());intent.putExtra("name",name);
                dialog.dismiss();startActivity(intent);return true;
            }
            if(HisiNsvc.looksLike(bytes)){
                Proxy.bump(this, "open.hisidb");
                java.io.File work=new java.io.File(getCacheDir(),"hisidb_work.nsvc");
                try(FileOutputStream stream=new FileOutputStream(work)){stream.write(bytes);}
                Intent intent=new Intent(this,HisiDbActivity.class);intent.putExtra("path",work.getPath());intent.putExtra("name",name);
                dialog.dismiss();startActivity(intent);return true;
            }
            if(Detect.prefix(bytes,"SQLite format 3\0")){
                Proxy.bump(this, "open.twin");
                java.io.File work=new java.io.File(getCacheDir(),"twin_work.db");
                try(FileOutputStream stream=new FileOutputStream(work)){stream.write(bytes);}
                Intent intent=new Intent(this,TwinActivity.class);intent.putExtra("path",work.getPath());intent.putExtra("name",name);
                dialog.dismiss();startActivity(intent);return true;
            }
            Proxy.bump(this, "open.sunplus");
            Db fresh=Db.parse(bytes);
            int correctedSatNames=fresh.fixReadyNilesatLabel();
            db=fresh;chipset=TYPES[0];fileName=name;
            sel.clear();undo.clear();dirty=false;mode=0;satFilter=-1;query="";fScr=0;fHd=0;fFav=-1;monthly=false;
            dialog.dismiss();showEditor();toast(correctedSatNames>0?"تم تصحيح اسم القمر إلى نايل سات في نسخة العمل؛ التصدير يحفظ الاسم الجديد":"تم فتح نسخة من الملف الجاهز؛ الأصل لا يتغير");return true;
        }catch(Exception e){toast("تعذر فتح الملف الجاهز: "+e.getMessage());return false;}
    }

    boolean homeShown = true;
    /** One-step-back stack: each screen deeper than home pushes the screen to return to (user 51460529). */
    final java.util.ArrayDeque<Runnable> backStack = new java.util.ArrayDeque<>();

    void showOpen() {
        homeShown = false;
        root.removeAllViews();
        LinearLayout l = vbox();
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(18), dp(18), dp(18), dp(18));
        LinearLayout c = vbox();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(20), dp(28), dp(20), dp(24));
        c.setBackground(rr(Theme.CARD, 22, Theme.LINE));
        TextView logo = tv("\u2726", 34, 0xFFFFFFFF, true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(rr(Theme.PUR, 20, 0));
        c.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView t = tv("محرر القنوات - " + chipset.title(), 24, Theme.TXT, true);
        t.setPadding(0, dp(14), 0, dp(6));
        c.addView(t);
        String openDesc = "إدارة ملفات قنوات ريسيفرات صن بلص بسهولة: تعريب، ترتيب، تنظيف، وتعديل الأقمار والترددات.\nالملف الأصلي لا يتغيّر أبداً، الحفظ يكون بملف جديد.";
        if (chipset instanceof GxChipset) openDesc = "جي إكس: نفس محرر صن بلص الكامل. تعديل الأسماء والحذف والترتيب والمعاينة؛ أدوات الأقمار والترددات والمفضلة غير متاحة لهذه الصيغة بعد. الحفظ لملف جديد، وقبول الريسيفر غير مجرّب.";
        else if (chipset instanceof ChmaxChipset) openDesc = "CHMax: نفس محرر صن بلص الكامل بكل الأدوات. الحفظ لملف جديد، وقبول الريسيفر غير مجرّب على جهاز.";
        else if (chipset instanceof TllChipset) openDesc = "LG: فتح ملف TLL، بحث وتعديل الأسماء والترتيب والإخفاء والحذف. الحفظ لملف جديد، والقبول على الشاشة غير مجرّب.";
        else if (chipset instanceof SamsungTvChipset) openDesc = "Samsung: فتح ملفات Channel_list_T، بحث وتعديل الأسماء والترتيب والإخفاء والحذف. الحفظ لملف جديد، والقبول على الشاشة غير مجرّب.";
        else if (chipset instanceof TwinChipset) openDesc = "توين: فتح قاعدة القنوات، بحث وتعديل الأسماء والحذف. الحفظ لملف جديد.";
        TextView s = tv(openDesc, 14, Theme.MUT, false);
        s.setGravity(Gravity.CENTER);
        c.addView(s);
        TextView open = pill("اختر الملف", true);
        open.setTextSize(18);
        open.setPadding(dp(14), dp(16), dp(14), dp(16));
        open.setOnClickListener(v -> pickFile(REQ_OPEN));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
        op.topMargin = dp(22);
        c.addView(open, op);
        TextView w = tv("احتفظ بنسخة احتياطية قبل تجربة الملف على الريسيفر.", 12, Theme.MUT, false);
        w.setGravity(Gravity.CENTER);
        w.setPadding(0, dp(16), 0, 0);
        c.addView(w);
        l.addView(c, new LinearLayout.LayoutParams(-1, -2));
        root.addView(l, new FrameLayout.LayoutParams(-1, -1));
    }

    void pickFile(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, req);
    }

    void startConvert(byte[] raw, String name) {
        final Uni uni; final String inFmt;
        try {
            if (Chmax.looksLike(raw)) { inFmt = "CHMax"; uni = Uni.fromChmax(Chmax.parse(raw)); }
            else if (raw.length >= 4 && raw[0] == 'd' && raw[1] == 'b') { uni = Uni.fromSunplus(Db.parse(raw)); inFmt = "صن بلص"; }
            else if (Detect.prefix(raw, "CDX\0")) { inFmt = "GX"; uni = Uni.fromGx(GxDb.parse(raw)); }
            else if (E2.looksLike(raw)) { uni = E2.parse(raw); inFmt = "Enigma2"; }
            else if (HisXml.looksLike(raw)) { Uni p = HisXml.parse(raw); if (p == null) throw new Exception("xml"); uni = p; inFmt = "HiSilicon"; }
            else if (FlashDump.looks(raw)) { uni = Uni.fromSunplus(FlashDump.read(raw)); inFmt = "قراءة فلاش (صن بلص)"; }
            else { uni = Uni.fromSunplus(Db.parse(raw)); inFmt = "صن بلص"; }
        } catch (Exception e) {
            new Dlg(this).setTitle("تحويل الصيغة").setMessage("الملف غير مدعوم للتحويل. الصيغ المدعومة: صن بلص وCHMax وHiSilicon وGX (أسماء فقط).").setPositiveButton("حسناً", null).show();
            return;
        }
        final java.util.List<String> opts = new java.util.ArrayList<>();
        final java.util.List<Integer> kinds = new java.util.ArrayList<>();
        if (!"صن بلص".equals(inFmt)) { opts.add("صن بلص (db15)"); kinds.add(0); }
        if (!"CHMax".equals(inFmt)) { opts.add("CHMax (chl)"); kinds.add(1); }
        if (!"HiSilicon".equals(inFmt)) { opts.add("HiSilicon (xml)"); kinds.add(2); }
        if (!"Enigma2".equals(inFmt)) { opts.add("Enigma2 (lamedb)"); kinds.add(3); }
        LinearLayout body = vbox();
        body.setPadding(dp(20), dp(8), dp(20), dp(4));
        TextView info = tv("الملف: " + name + "\nالصيغة الحالية: " + inFmt + "\n" + uni.summary(), 14, Theme.TXT, false);
        info.setPadding(0, 0, 0, dp(10));
        body.addView(info);
        final CheckBox tat = new CheckBox(this);
        tat.setText("تطويل الأسماء العربية (توحيد الطول)");
        tat.setTextColor(Theme.TXT);
        tat.setTextSize(13);
        tat.setChecked(false);
        body.addView(tat);
        TextView pick = tv("اختر الصيغة المطلوبة:", 14, Theme.MUT, false);
        pick.setPadding(0, 0, 0, dp(6));
        body.addView(pick);
        final AlertDialog[] dh = new AlertDialog[1];
        for (int i = 0; i < opts.size(); i++) {
            final int idx = i;
            TextView o = pill(opts.get(i), false);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.setMargins(0, dp(4), 0, dp(4));
            o.setOnClickListener(v -> { dh[0].dismiss(); doConvert(uni, inFmt, name, opts.get(idx), kinds.get(idx), tat.isChecked()); });
            body.addView(o, op);
        }
        // system AlertDialog: centered by default, no window-attribute patching
        dh[0] = new Dlg(this).setTitle("تحويل الصيغة").setView(body).setNegativeButton("إلغاء", null).show();
    }

    void doConvert(Uni uni, String inFmt, String name, String outLabel, int kind, boolean tatweel) {
        if (tatweel) {
            int target = Math.min(maxLen, Math.max(10, RemoteConfig.i("convert.tatweel_target", 20)));
            int n = 0;
            for (Uni.Ch c : uni.chs) {
                if (!Tools.hasAr(c.name)) continue;
                String nn = Tools.kashida(c.name, target, Math.min(maxLen, 40));
                if (!nn.equals(c.name)) { c.name = nn; n++; }
            }
            if (n > 0) uni.notes.add("اتطوّلت " + n + " أسماء عربية لتوحيد الطول (تقريبي)");
        }
        byte[] out; String ext, label;
        if (kind == 0) { out = uni.toSunplus(); ext = "bin"; label = "sunplus"; }
        else if (kind == 1) { out = uni.toChmax(); ext = "chl"; label = "chmax"; }
        else if (kind == 3) { out = E2.write(uni); ext = "lamedb"; label = "e2"; }
        else { out = HisXml.write(uni); ext = "xml"; label = "hisilicon"; }
        convPending = out;
        convLabel = label;
        StringBuilder rep = new StringBuilder();
        rep.append("من ").append(inFmt).append(" إلى ").append(outLabel).append("\n").append(uni.summary());
        for (String n : uni.notes) rep.append("\n- ").append(n);
        rep.append("\n\nالناتج محفوظ في ملف جديد ولم يُجرَّب على ريسيفر حقيقي بعد.");
        convReport = rep.toString();
        String base = name.replaceAll("\\.[^.]+$", "");
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_TITLE, base + "-" + label + "." + ext);
        startActivityForResult(it, REQ_CONV_SAVE);
    }

    void showHisiChoice() {
        LinearLayout body = vbox();
        body.setPadding(dp(20), dp(8), dp(20), dp(4));
        body.addView(tv("ملفات HiSilicon نوعين: xml (channel_list) أو db (NSVC). اختَر النوع، أو سيب التطبيق يكتشفه من الملف اللي تختاره.", 14, Theme.MUT, false));
        final AlertDialog[] dh = new AlertDialog[1];
        String[] opts = {"ملف xml (channel_list)", "ملف db (NSVC)", "اكتشف النوع تلقائياً"};
        for (int i = 0; i < opts.length; i++) {
            final int k = i;
            TextView o = pill(opts[i], false);
            o.setOnClickListener(v -> {
                dh[0].dismiss();
                chipset = byId(k == 1 ? "hisidb" : "hisi");
                pickFile(REQ_OPEN);
            });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.setMargins(0, dp(4), 0, dp(4));
            body.addView(o, op);
        }
        dh[0] = new Dlg(this).setTitle("HiSilicon").setView(body).setNegativeButton("إلغاء", null).show();
    }

    // ---------- دمج ملفات القنوات ----------
    /** Merge entry point: first ask where the files come from, every time. */
    void mergeSheet() {
        LinearLayout body = vbox();
        body.setPadding(dp(20), dp(8), dp(20), dp(4));
        TextView info = tv("الملفات جاية من فين؟", 14, Theme.MUT, false);
        info.setPadding(0, 0, 0, dp(10));
        body.addView(info);
        final AlertDialog[] dh = new AlertDialog[1];
        TextView lib = pill("\uD83D\uDCDA  مكتبة الملفات جوه البرنامج", true);
        TextView ext = pill("\uD83D\uDCF1  من الموبايل (اختار ملفات)", false);
        lib.setOnClickListener(v -> { dh[0].dismiss(); mergeLibrarySheet(); });
        ext.setOnClickListener(v -> { dh[0].dismiss(); mergeFormatSheet(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        body.addView(lib, lp);
        body.addView(ext, new LinearLayout.LayoutParams(-1, -2));
        dh[0] = new Dlg(this).setTitle("دمج ملفات القنوات").setView(body)
                .setNegativeButton("إلغاء", null).show();
    }

    /** Files bundled inside the app: pick two or more of the same format, then merge. */
    void mergeLibrarySheet() {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(12));
        b.addView(tv("اختَر ملفين أو أكتر من نفس الصيغة. الملف الناتج بنفس الصيغة.", 13, Theme.MUT, false));
        final java.util.List<String[]> items = new java.util.ArrayList<>();
        final java.util.List<TextView> pills = new java.util.ArrayList<>();
        final java.util.List<Boolean> sel = new java.util.ArrayList<>();
        try (InputStream in = getAssets().open("starters/index.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) bytes.write(buf, 0, n);
            org.json.JSONArray entries = new org.json.JSONArray(bytes.toString("UTF-8"));
            for (int i = 0; i < entries.length(); i++) {
                org.json.JSONObject e = entries.getJSONObject(i);
                String asset = e.getString("asset");
                if (!(asset.endsWith(".bin") || asset.endsWith(".chl") || asset.endsWith(".xml"))) continue;
                items.add(new String[]{asset, cleanStarterText(e.getString("name")), "asset"});
            }
        } catch (Exception e) {
            b.addView(tv("تعذر تحميل فهرس الملفات", 14, Theme.RED, true));
        }
        // files added on the server, merged with the bundled ones
        try {
            org.json.JSONArray srv = Starters.entries();
            for (int i = 0; i < srv.length(); i++) {
                org.json.JSONObject e = srv.getJSONObject(i);
                String url = e.optString("url", "");
                String nm = e.optString("name", "");
                if (url.isEmpty() || nm.isEmpty()) continue;
                int ch = e.optInt("channels", 0);
                items.add(new String[]{url, ch > 0 ? nm + "  •  " + ch + " قناة" : nm, "server"});
            }
        } catch (Throwable ignored) { }
        if (items.isEmpty()) b.addView(tv("مفيش ملفات قابلة للدمج جوه البرنامج.", 13, Theme.MUT, false));
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            TextView p = pill(items.get(i)[1], false);
            p.setOnClickListener(v -> {
                boolean now = !sel.get(idx);
                sel.set(idx, now);
                p.setBackground(rr(now ? Theme.PUR : Theme.CARD, 14, Theme.LINE));
                p.setTextColor(now ? 0xFFFFFFFF : Theme.TXT);
            });
            sel.add(false);
            pills.add(p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(4), 0, dp(4));
            b.addView(p, lp);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(b);
        final AlertDialog[] dh = new AlertDialog[1];
        Dlg wb = new Dlg(this);
        wb.setTitle("مكتبة الملفات").setView(sv).setNegativeButton("إلغاء", null)
          .setPositiveButton("دمج المختار", (d, w) -> {
              java.util.List<String[]> chosen = new java.util.ArrayList<>();
              for (int i = 0; i < items.size(); i++) if (sel.get(i)) chosen.add(items.get(i));
              mergeAssets(chosen);
          });
        dh[0] = wb.show();
    }

    /** Read the chosen in-app files and run the merge. */
    void mergeAssets(java.util.List<String[]> chosen) {
        if (chosen.size() < 2) { toast("اختَر ملفين على الأقل."); return; }
        int fmt = -1;
        for (String[] c : chosen) {
            String ref = c[0];
            int f = ref.endsWith(".chl") ? 1 : ref.endsWith(".xml") ? 2 : 0;
            if ("server".equals(c.length > 2 ? c[2] : "asset")) {
                // server entries declare their format; anything unknown is treated as db15
                f = ref.contains(".chl") ? 1 : ref.contains(".xml") ? 2 : 0;
            }
            if (fmt == -1) fmt = f;
            else if (fmt != f) { toast("اختَر ملفات من نفس الصيغة."); return; }
        }
        final int fmtFinal = fmt;
        toast("جاري تجهيز الملفات…");
        new Thread(() -> {
            java.util.List<String> names = new java.util.ArrayList<>();
            java.util.List<byte[]> blobs = new java.util.ArrayList<>();
            boolean failed = false;
            for (String[] c : chosen) {
                names.add(c[1]);
                boolean server = c.length > 2 && "server".equals(c[2]);
                try {
                    if (server) {
                        org.json.JSONObject e = null;
                        org.json.JSONArray srv = Starters.entries();
                        for (int i = 0; i < srv.length(); i++) {
                            org.json.JSONObject x = srv.getJSONObject(i);
                            if (c[0].equals(x.optString("url", ""))) { e = x; break; }
                        }
                        byte[] data = e == null ? null : Starters.bytes(MainActivity.this, e);
                        blobs.add(data == null ? new byte[0] : data);
                        if (data == null) failed = true;
                    } else {
                        java.io.InputStream in = getAssets().open(c[0]);
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192]; int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        in.close();
                        blobs.add(out.toByteArray());
                    }
                } catch (Exception e) { blobs.add(new byte[0]); failed = true; }
            }
            final java.util.List<String> fNames = names;
            final java.util.List<byte[]> fBlobs = blobs;
            final boolean fail = failed;
            runOnUiThread(() -> {
                if (fail) toast("تعذر تنزيل ملف من السيرفر: " + Starters.lastError);
                finishMerge(fmtFinal, fNames, fBlobs);
            });
        }, "merge-read").start();
    }

    void mergeFormatSheet() {
        LinearLayout body = vbox();
        body.setPadding(dp(20), dp(8), dp(20), dp(4));
        TextView info = tv("اختَر الصيغة. الملف الناتج بنفس الصيغة، بدون تحويل.", 14, Theme.MUT, false);
        info.setPadding(0, 0, 0, dp(8));
        body.addView(info);
        final AlertDialog[] dh = new AlertDialog[1];
        String[] names = {"صن بلص  db15  (.bin)", "CHMax  (.chl)", "HiSilicon  (.xml)"};
        for (int i = 0; i < names.length; i++) {
            final int f = i;
            TextView o = pill(names[i], false);
            o.setOnClickListener(v -> { dh[0].dismiss(); pickMergeFiles(f); });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.setMargins(0, dp(4), 0, dp(4));
            body.addView(o, op);
        }
        TextView h = tv("صيغ مش مدعومة في الدمج", 14, Theme.WARN_TXT, true);
        h.setPadding(0, dp(12), 0, dp(2));
        body.addView(h);
        body.addView(tv("GX .db: أسماء بدون ترددات\nTwin .db و nsvc: يُعدَّلان مباشرة\nمونتاج: بدون قارئ للملف\nLG TLL و Samsung ZIP: بدون كاتب\nدامب الفلاش: مش ملف قنوات", 12, Theme.MUT, false));
        dh[0] = new Dlg(this).setTitle("دمج ملفات القنوات").setView(body).setNegativeButton("إلغاء", null).show();
    }

    void pickMergeFiles(int fmt) {
        mergeFmt = fmt;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        if (fmt == 2) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/xml", "application/xml"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_MERGE_PICK);
    }

    void runMerge(final java.util.List<Uri> uris) {
        final java.util.List<String> names = new java.util.ArrayList<>();
        final java.util.List<byte[]> blobs = new java.util.ArrayList<>();
        for (Uri u : uris) {
            names.add(nameOf(u));
            try { blobs.add(readAll(u, 30_000_000)); }
            catch (Exception e) { blobs.add(new byte[0]); }
        }
        finishMerge(mergeFmt, names, blobs);
    }

    /** Merge already-loaded files (used by both the device picker and the in-app library). */
    void finishMerge(int fmt, java.util.List<String> names, java.util.List<byte[]> blobs) {
        mergeFmt = fmt;
        Merge.Res r = Merge.run(mergeFmt, names, blobs);
        if (r.kept == 0) {
            toast("مفيش قنوات اتقرأت من الملفات المختارة. اتأكد إن الصيغة صح.");
            return;
        }
        mergePending = r.out;
        mergeExt = r.ext;
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        mergeName = "merged-" + date + "." + r.ext;
        mergeReport = Merge.report(r, mergeName);
        Proxy.bump(this, "merge." + r.ext);
        showMergeResult();
    }

    /** Open the merged output straight in the editor; it is already built in memory. */
    void openMerged() {
        if (mergePending == null) { toast("مفيش ملف ناتج. اعمل دمج الأول."); return; }
        byte[] raw = mergePending;
        try {
            if (mergeFmt == 1) {
                db = ChmaxDb.from(Chmax.parse(raw));
                chipset = byId("chmax");
            } else if (mergeFmt == 2) {
                chipset = byId("hisi");
                db = (Db) chipset.parse(raw);
            } else {
                db = Db.parse(raw);
                chipset = byId("sunplus");
            }
            fileName = mergeName;
            sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
            fScr = 0; fHd = 0; fFav = -1;
            Proxy.bump(this, "open.merge");
            showEditor();
        } catch (Exception e) {
            toast("تعذر فتح الملف الناتج: " + e.getMessage());
        }
    }

    void showMergeResult() {
        homeShown = false;
        backStack.push(() -> showHome());
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        TextView t = tv("نتيجة الدمج", 22, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView body = tv(mergeReport, 14, Theme.TXT, false);
        body.setLineSpacing(dp(4), 1f);
        body.setPadding(0, dp(10), 0, dp(10));
        l.addView(body);
        TextView save = pill("حفظ الملف المدمج", true);
        save.setTextSize(17);
        save.setOnClickListener(v -> {
            Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("*/*");
            it.putExtra(Intent.EXTRA_TITLE, mergeName);
            startActivityForResult(it, REQ_MERGE_SAVE);
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(0, dp(4), 0, dp(8));
        l.addView(save, sp);
        TextView editOut = pill("تعديل الناتج", false);
        editOut.setTextSize(16);
        editOut.setOnClickListener(v -> openMerged());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.setMargins(0, 0, 0, dp(8));
        l.addView(editOut, ep);
        TextView back = pill("رجوع", false);
        back.setOnClickListener(v -> leaveMainScreen());
        l.addView(back, new LinearLayout.LayoutParams(-1, -2));
        TextView note = tv("الملف بيتحفظ كملف جديد، والأصل ما بيتغيرش. الملف الناتج محتاج تجربة على ريسيفر.", 12, Theme.MUT, false);
        note.setPadding(0, dp(10), 0, 0);
        l.addView(note);
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception e) { }
        return "db.bin";
    }

    byte[] readAll(Uri u, long max) throws Exception {
        InputStream in = getContentResolver().openInputStream(u);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        long tot = 0;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
            tot += n;
            if (tot > max) throw new Exception("الملف كبير جداً");
        }
        in.close();
        return bo.toByteArray();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_MERGE_PICK) {
            final java.util.List<Uri> picked = new java.util.ArrayList<>();
            if (res == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++)
                        if (clip.getItemAt(i).getUri() != null) picked.add(clip.getItemAt(i).getUri());
                } else if (data.getData() != null) picked.add(data.getData());
            }
            if (picked.isEmpty()) return;
            runMerge(picked);
            return;
        }
        if (req == REQ_REPORT_ATTACHMENTS) {
            reportAttachments.clear();
            if (res == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        Uri item = clip.getItemAt(i).getUri();
                        if (item != null && !reportAttachments.contains(item)) reportAttachments.add(item);
                    }
                } else if (data.getData() != null) {
                    reportAttachments.add(data.getData());
                }
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                for (Uri item : reportAttachments) {
                    try { getContentResolver().takePersistableUriPermission(item, flags & Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                    catch (Exception ignored) { }
                }
            }
            updateReportAttachmentStatus();
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try {
            if(req==REQ_GX_SAVE){
                Proxy.bump(this, "save.gx");
                byte[] result=gxWork.write();
                try(OutputStream stream=getContentResolver().openOutputStream(u,"wt")){stream.write(result);}
                toast("تم حفظ ملف جديد. قبول الريسيفر غير مجرّب");return;
            }
            if (req == REQ_INSPECT) {
                byte[] raw=readAll(u,30_000_000);
                new Dlg(this).setTitle("فحص الملف").setMessage(inspectReport(raw,nameOf(u))).setPositiveButton("إغلاق",null).show();
                return;
            }
            if (req == REQ_CONV_PICK) {
                byte[] raw = readAll(u, 30_000_000);
                startConvert(raw, nameOf(u));
                return;
            }
            if (req == REQ_CONV_SAVE) {
                if (convPending == null) return;
                byte[] out = convPending; convPending = null;
                try (OutputStream stream = getContentResolver().openOutputStream(u, "wt")) { stream.write(out); }
                Proxy.bump(this, "convert." + convLabel);
                new Dlg(this).setTitle("تم التحويل").setMessage(convReport).setPositiveButton("حسناً", null).show();
                return;
            }
            if (req == REQ_MERGE_SAVE) {
                if (mergePending == null) return;
                byte[] out = mergePending; mergePending = null;
                try (OutputStream stream = getContentResolver().openOutputStream(u, "wt")) { stream.write(out); }
                toast("تم حفظ " + mergeName);
                new Dlg(this).setTitle("تم الحفظ").setMessage(mergeReport + "\n\n" + mergeName).setPositiveButton("حسناً", null).show();
                return;
            }
            if (req == REQ_OPEN) {
                byte[] raw = readAll(u, 30_000_000);
                if (HisiNsvc.looksLike(raw) || (chipset instanceof HisiDbChipset && Detect.prefix(raw, "SQLite format 3\0"))) {
                    Proxy.bump(this, "open.hisidb");
                    java.io.File f = new java.io.File(getCacheDir(), "hisidb_work.nsvc");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, HisiDbActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (Chmax.looksLike(raw) || Detect.prefix(raw, "CDX\0")) {
                    Proxy.bump(this, Chmax.looksLike(raw) ? "open.chmax" : "open.gx");
                    Db cd = Chmax.looksLike(raw) ? ChmaxDb.from(Chmax.parse(raw)) : GxDb.parse(raw);
                    db = cd;
                    fileName = nameOf(u);
                    sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
                    fScr = 0; fHd = 0; fFav = -1;
                    showEditor();
                    return;
                }
                if (chipset instanceof TllChipset && Tll.looksLike(raw)) {
                    Proxy.bump(this, "open.lgtv");
                    java.io.File f = new java.io.File(getCacheDir(), "tll_work.TLL");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, TwinActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (chipset instanceof SamsungTvChipset && SamsungZip.looksLike(raw)) {
                    Proxy.bump(this, "open.samsungtv");
                    java.io.File f = new java.io.File(getCacheDir(), "samsung_work.zip");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, TwinActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (Detect.prefix(raw, "SQLite format 3\0")) {
                    Proxy.bump(this, "open.sqltv");
                    java.io.File f = new java.io.File(getCacheDir(), "twin_work.db");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, TwinActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (chipset instanceof TwinChipset && chipset.detect(raw)) {
                    Proxy.bump(this, "open.twin");
                    java.io.File f = new java.io.File(getCacheDir(), "twin_work.db");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, TwinActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (Montage.looksLike(raw)) {
                    Proxy.bump(this, "open.montage");
                    java.io.File f = new java.io.File(getCacheDir(), "montage_work.bin");
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(raw); fo.close();
                    Intent it = new Intent(this, TwinActivity.class);
                    it.putExtra("path", f.getPath());
                    it.putExtra("name", nameOf(u));
                    startActivity(it);
                    return;
                }
                if (!chipset.detect(raw) && FlashDump.looks(raw)) {
                    try {
                        Proxy.bump(this, "open.flashdump");
                        chipset = TYPES[0];
                        db = FlashDump.read(raw);
                        fileName = nameOf(u);
                        sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
                        fScr = 0; fHd = 0; fFav = -1;
                        showEditor();
                        new Dlg(this).setTitle("قراءة فلاش")
                            .setMessage("هذا الملف قراءة كاملة لفلاش الريسيفر، فاستخرجنا منه القنوات وفتحناها كملف قنوات عادي.\n\nلو حفظت الآن، الحفظ يكون ملف db15 عادي وليس نسخة فلاش. الملف الأصلي لا يتغير.")
                            .setPositiveButton("حسناً", null).show();
                    } catch (Exception error) { toast("خطأ: " + error.getMessage()); }
                    return;
                }
                if (!chipset.detect(raw)) {
                    new Dlg(this).setTitle("الملف غير مدعوم").setMessage(inspectReport(raw,nameOf(u))).setPositiveButton("حسناً", null).show();
                    return;
                }
                Proxy.bump(this, "open." + chipset.id());
                Db d = (Db) chipset.parse(raw);
                db = d;
                fileName = nameOf(u);
                sel.clear(); undo.clear(); dirty = false; mode = 0; satFilter = -1; query = "";
                fScr = 0; fHd = 0; fFav = -1;
                showEditor();
            } else if (req == REQ_IMPORT) {
                chooseSatFor(Tp.parseFree(new String(readAll(u, 2_000_000), "UTF-8")));
            } else if (req == REQ_MATCH) {
                matchSheet(Db.parse(readAll(u, 30_000_000)), nameOf(u));
            } else if (req == REQ_FW_SAVE) {
                if (pendingFwFile == null) return;
                java.io.File src = new java.io.File(pendingFwFile);
                OutputStream os = getContentResolver().openOutputStream(u, "wt");
                os.write(FileUpdate.read(src));
                os.flush();
                os.close();
                src.delete();
                Proxy.bump(this, "save.firmware");
                toast("تم حفظ السوفتوير على جهازك");
                pendingFwFile = null;
            } else if (req == REQ_LIBRARY_EXPORT) {
                if (pendingLibraryExport == null) return;
                byte[] out = Library.read(this, pendingLibraryExport);
                OutputStream os = getContentResolver().openOutputStream(u, "wt");
                os.write(out);
                os.flush();
                os.close();
                Proxy.bump(this, "save.library");
                toast("تم تصدير نسخة من ملفك");
                pendingLibraryExport = null;
            } else if (req == REQ_SAVE) {
                byte[] out = db.write();
                OutputStream os = getContentResolver().openOutputStream(u, "wt");
                os.write(out);
                os.flush();
                os.close();
                dirty = false;
                refresh();
                Proxy.bump(this, "save.sunplus");
                toast("تم حفظ الملف الجديد (" + out.length + " بايت)");
                if (monthly) { monthly = false; scanChecklist(); }
            }
        } catch (Exception e) {
            toast("خطأ: " + e.getMessage());
        }
    }

    // ================= state helpers =================
    List<byte[]> cur() { return mode == 2 ? db.tps : (mode == 1 ? db.radio : db.tv); }
    List<byte[]> chs() { return mode == 1 ? db.radio : db.tv; }

    void pushUndo() {
        undo.add(new Object[]{new ArrayList<>(db.sats), new ArrayList<>(db.tps), new ArrayList<>(db.tv), new ArrayList<>(db.radio)});
        if (undo.size() > 30) undo.remove(0);
        dirty = true;
    }

    @SuppressWarnings("unchecked")
    void doUndo() {
        if (undo.isEmpty()) { toast("لا يوجد ما يمكن التراجع عنه"); return; }
        Object[] s = undo.remove(undo.size() - 1);
        db.sats = (List<byte[]>) s[0]; db.tps = (List<byte[]>) s[1]; db.tv = (List<byte[]>) s[2]; db.radio = (List<byte[]>) s[3];
        sel.clear();
        refresh();
        toast("تم التراجع");
    }

    List<byte[]> selected() {
        List<byte[]> r = new ArrayList<>();
        for (byte[] c : cur()) if (sel.contains(c)) r.add(c);
        return r;
    }

    int indexOf(List<byte[]> l, byte[] c) {
        for (int i = 0; i < l.size(); i++) if (l.get(i) == c) return i;
        return -1;
    }

    void replaceIn(List<byte[]> l, byte[] old, byte[] nw) {
        int i = indexOf(l, old);
        if (i < 0) return;
        l.set(i, nw);
        if (sel.remove(old)) sel.add(nw);
    }

    int tpSat(byte[] t) { return Db.u16(t, 20); }

    int chCountForTp(int tpIdx) {
        int n = 0;
        for (byte[] c : db.tv) if (Db.chTp(c) == tpIdx) n++;
        for (byte[] c : db.radio) if (Db.chTp(c) == tpIdx) n++;
        return n;
    }

    int chCountForSat(int si) {
        int n = 0;
        for (byte[] c : db.tv) if (db.satIndexOf(c) == si) n++;
        for (byte[] c : db.radio) if (db.satIndexOf(c) == si) n++;
        return n;
    }

    // ================= editor =================
    void showEditor() {
        root.removeAllViews();
        LinearLayout l = vbox();
        Theme.applyBackground(l);

        LinearLayout tb = hbox();
        tb.setBackgroundColor(Theme.CARD);
        tb.setPadding(dp(10), dp(8), dp(10), dp(8));
        TextView logo = tv("\u2726", 18, 0xFFFFFFFF, true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(rr(Theme.PUR, 10, 0));
        tb.addView(logo, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout tc = vbox();
        tc.setPadding(dp(10), 0, dp(6), 0);
        tc.addView(tv("محرر القنوات - صن بلص", 15, Theme.TXT, true));
        title = tv("", 11, Theme.MUT, false);
        title.setSingleLine();
        tc.addView(title);
        tb.addView(tc, lp(0, -2, 1));
        TextView bUndo = tv("\u21B6", 22, Theme.PUR, true);
        bUndo.setPadding(dp(10), 0, dp(10), 0);
        bUndo.setOnClickListener(v -> doUndo());
        tb.addView(bUndo);
        TextView bSet = tv("\u2699", 22, Theme.PUR, true);
        bSet.setPadding(dp(10), 0, dp(10), 0);
        bSet.setOnClickListener(v -> settingsSheet());
        tb.addView(bSet);
        TextView bOpen = tv("\uD83D\uDCC2", 20, Theme.PUR, false);
        bOpen.setPadding(dp(10), 0, dp(10), 0);
        bOpen.setOnClickListener(v -> pickFile(REQ_OPEN));
        tb.addView(bOpen);
        TextView bExp = pill("تصدير", true);
        bExp.setPadding(dp(14), dp(6), dp(14), dp(6));
        bExp.setOnClickListener(v -> exportSheet());
        tb.addView(bExp);
        l.addView(tb);

        LinearLayout ct = hbox();
        ct.setPadding(dp(10), dp(8), dp(10), dp(4));
        String[] ic = {"\uD83D\uDCFA", "\uD83D\uDCFB", "\u2630"};
        LinearLayout seg = hbox();
        seg.setBackground(rr(Theme.PUR_L, 12, 0));
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextView t = tv(ic[i], 18, Theme.PUR, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(12), dp(8), dp(12), dp(8));
            t.setOnClickListener(v -> { mode = m; sel.clear(); refresh(); });
            modeBtns[i] = t;
            seg.addView(t);
        }
        ct.addView(seg);
        filterBtn = tv("\u25BD", 18, Theme.PUR, true);
        filterBtn.setGravity(Gravity.CENTER);
        filterBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        filterBtn.setOnClickListener(v -> filterSheet());
        LinearLayout.LayoutParams fp = lp(-2, -2, 0);
        fp.setMargins(dp(8), 0, dp(8), 0);
        ct.addView(filterBtn, fp);
        satBtn = tv("كل الأقمار", 14, Theme.TXT, true);
        satBtn.setGravity(Gravity.CENTER);
        satBtn.setSingleLine();
        satBtn.setBackground(rr(Theme.CARD, 12, Theme.LINE));
        satBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        satBtn.setOnClickListener(v -> pickSat());
        ct.addView(satBtn, lp(0, -2, 1));
        l.addView(ct);

        search = edit(query, "بحث بالاسم", InputType.TYPE_CLASS_TEXT);
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { query = e.toString(); refresh(); }
        });
        LinearLayout.LayoutParams sp = lp(-1, -2, 0);
        sp.setMargins(dp(10), dp(2), dp(10), dp(2));
        l.addView(search, sp);

        LinearLayout th = hbox();
        th.setPadding(dp(10), dp(6), dp(10), dp(6));
        hdrCb = new CheckBox(this);
        hdrCb.setOnClickListener(v -> {
            if (hdrCb.isChecked()) sel.addAll(shown); else sel.removeAll(shown);
            adapter.notifyDataSetChanged();
            updateStatus();
        });
        th.addView(hdrCb);
        th.addView(tv("الرقم", 12, Theme.MUT, true), lp(dp(92), -2, 0));
        th.addView(tv("القناة", 12, Theme.MUT, true), lp(0, -2, 1));
        th.addView(tv("إجراءات", 12, Theme.MUT, true));
        l.addView(th);

        list = new ListView(this);
        list.setDividerHeight(0);
        list.setBackgroundColor(0x00000000);
        list.addHeaderView(buildHeader(), null, false);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public int getViewTypeCount() { return 2; }
            public int getItemViewType(int i) { return mode == 2 ? 1 : 0; }
            public View getView(int i, View cv, ViewGroup p) { return mode == 2 ? tpRow(i, cv) : chRow(i, cv); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            int k = i - list.getHeaderViewsCount();
            if (k < 0 || k >= shown.size()) return;
            byte[] c = shown.get(k);
            if (!sel.remove(c)) sel.add(c);
            adapter.notifyDataSetChanged();
            updateStatus();
        });

        FrameLayout mid = new FrameLayout(this);
        mid.addView(list, new FrameLayout.LayoutParams(-1, -1));
        fab = tv("\u2191", 22, 0xFFFFFFFF, true);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(arrowBg());
        fab.setElevation(dp(10));
        fab.setOnClickListener(v -> list.smoothScrollToPosition(0));
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(dp(52), dp(52));
        fl.gravity = Gravity.BOTTOM | Gravity.LEFT;
        fl.setMargins(dp(14), 0, 0, dp(14));
        mid.addView(fab, fl);
        TextView fabDn = tv("\u2193", 22, 0xFFFFFFFF, true);
        fabDn.setGravity(Gravity.CENTER);
        fabDn.setBackground(arrowBg());
        fabDn.setElevation(dp(10));
        fabDn.setOnClickListener(v -> list.smoothScrollToPosition(Math.max(0, adapter.getCount() + list.getHeaderViewsCount() - 1)));
        FrameLayout.LayoutParams fl2 = new FrameLayout.LayoutParams(dp(52), dp(52));
        fl2.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        fl2.setMargins(0, 0, dp(14), dp(14));
        mid.addView(fabDn, fl2);
        l.addView(mid, lp(-1, 0, 1));

        selBar = hbox();
        selBar.setBackgroundColor(Theme.CARD);
        selBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        selInfo = tv("", 13, Theme.TXT, true);
        selBar.addView(selInfo, lp(0, -2, 1));
        String[] sn = {"تحريك", "مفضلة", "حذف", "إلغاء"};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            TextView b = pill(sn[i], i == 2);
            b.setPadding(dp(10), dp(8), dp(10), dp(8));
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                if (k == 0) moveDlg(); else if (k == 1) favDlg(); else if (k == 2) deleteSel();
                else { sel.clear(); adapter.notifyDataSetChanged(); updateStatus(); }
            });
            LinearLayout.LayoutParams bp = lp(-2, -2, 0);
            bp.setMargins(dp(3), 0, dp(3), 0);
            selBar.addView(b, bp);
        }
        selBar.setVisibility(View.GONE);
        l.addView(selBar);

        root.addView(l, new FrameLayout.LayoutParams(-1, -1));
        refresh();
    }

    View buildHeader() {
        LinearLayout h = vbox();
        statsBox = vbox();
        h.addView(statsBox);
        actionsBox = vbox();
        h.addView(actionsBox);
        return h;
    }

    void fillStats() {
        statsBox.removeAllViews();
        int scr = 0, fav = 0;
        for (byte[] c : db.tv) { if (Db.chScr(c)) scr++; if (Db.chFav(c) != 0) fav++; }
        for (byte[] c : db.radio) { if (Db.chScr(c)) scr++; if (Db.chFav(c) != 0) fav++; }
        String[][] st = {{"التلفزيونية", "" + db.tv.size()}, {"الإذاعية", "" + db.radio.size()}, {"مشفّرة", "" + scr},
                {"مفضّلة", "" + fav}, {"الترددات", "" + db.tps.size()}, {"الأقمار", "" + db.sats.size()}};
        LinearLayout g = vbox();
        LinearLayout row = null;
        for (int i = 0; i < st.length; i++) {
            if (i % 3 == 0) { row = hbox(); g.addView(row); }
            LinearLayout b = vbox();
            b.setGravity(Gravity.CENTER);
            b.setBackground(rr(Theme.CARD, 14, Theme.LINE));
            b.setPadding(dp(6), dp(8), dp(6), dp(8));
            b.addView(tv(st[i][1], 18, Theme.PUR, true));
            b.addView(tv(st[i][0], 11, Theme.MUT, false));
            LinearLayout.LayoutParams gp = lp(0, -2, 1);
            gp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(b, gp);
        }
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(8), dp(6), dp(8), 0);
        f.addView(g);
        statsBox.addView(f);
    }

    void fillActions() {
        actionsBox.removeAllViews();
        LinearLayout in = vbox();
        in.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout hd = hbox();
        hd.addView(tv("إدارة وتحرير القنوات", 16, Theme.TXT, true), lp(0, -2, 1));
        hd.addView(tv(actionsOpen ? "\u25B2" : "\u25BC", 14, Theme.PUR, true));
        hd.setOnClickListener(v -> { actionsOpen = !actionsOpen; fillActions(); });
        in.addView(hd);
        {
            TextView lb = pill("تحميل صور القنوات", true);
            lb.setOnClickListener(v -> downloadLogos());
            LinearLayout.LayoutParams lbp = lp(-1, -2, 0);
            lbp.bottomMargin = dp(8);
            in.addView(lb, 0, lbp);
            TextView mb = pill("تحديث شهري (خطوة بخطوة)", true);
            mb.setOnClickListener(v -> monthlySheet());
            LinearLayout.LayoutParams mbp = lp(-1, -2, 0);
            mbp.bottomMargin = dp(8);
            in.addView(mb, 0, mbp);
            TextView lib = pill("حفظ نسخة في ملفاتي", false);
            lib.setOnClickListener(v -> saveCurrentLibraryPrompt());
            LinearLayout.LayoutParams libp = lp(-1, -2, 0);
            libp.bottomMargin = dp(8);
            in.addView(lib, 0, libp);
        }
        if (actionsOpen) {
            String[] names = {
                "المطابقة لملف آخر", "التعريب التلقائي", "إلغاء كل المفضلات", "ترتيب حسب التصنيفات", "تنظيف قنوات التجربة",
                "تنظيف القنوات الإباحية", "التنسيق والتجميل", "ترتيب حسب قائمة الأقمار",
                "التطويل العربي وتوحيد الأطوال", "إدارة الأقمار وترتيبها", "بحث عن ترددات جديدة (إنترنت)", "إضافة تردد أو لصق ترددات",
                "حذف القنوات المشفّرة", "حذف المكرّر", "ترتيب بالاسم", "تنظيف الأسماء (حذف التطويل)", "عن البرنامج", "معاينة مثل شاشة الريسيفر"};
            String[] icons = {"\u21C4", "\u0639", "\u2606", "\u2630", "\uD83E\uDDEA", "\uD83D\uDEE1", "\u2728", "\u21C5",
                "\u2194", "\uD83D\uDEF0", "\uD83D\uDCE1", "+", "\uD83D\uDD12", "\u29C9", "A\u2193", "\u2715", "i", "\uD83D\uDCFA"};
            // GX mapping covers names/order/deletion only; tools needing TP, sat-link, favorites or CA data are hidden for it.
            final java.util.Set<Integer> gxGated = new java.util.HashSet<>(java.util.Arrays.asList(0, 2, 7, 9, 10, 11, 12));
            boolean gxLimit = db instanceof GxDb;
            for (int i = 0; i < names.length; i++) {
                if (gxLimit && gxGated.contains(i)) continue;
                final int k = i;
                LinearLayout r = hbox();
                r.setBackground(rr(Theme.FIELD, 12, 0));
                r.setPadding(dp(10), dp(10), dp(10), dp(10));
                TextView ib = tv(icons[i], 16, Theme.PUR, true);
                ib.setGravity(Gravity.CENTER);
                r.addView(ib, new LinearLayout.LayoutParams(dp(32), -2));
                r.addView(tv(names[i], 14, Theme.TXT, false), lp(0, -2, 1));
                r.setOnClickListener(v -> action(k));
                LinearLayout.LayoutParams rp = lp(-1, -2, 0);
                rp.topMargin = dp(6);
                in.addView(r, rp);
            }
        }
        actionsBox.addView(card(in));
    }

    void action(int k) {
        switch (k) {
            case 0: pickFile(REQ_MATCH); break;
            case 1: arabizeSheet(); break;
            case 2: clearFavs(); break;
            case 3: catSheet(); break;
            case 4: deleteWhere("حذف قنوات التجربة", c -> Arab.isTest(Arab.clean(Db.chName(c)))); break;
            case 5: deleteWhere("حذف القنوات الإباحية", c -> Arab.isAdult(Db.chName(c))); break;
            case 6: beautifyAll(); break;
            case 7: sortChannels(1); break;
            case 8: kashidaSheet(); break;
            case 9: satsSheet(); break;
            case 10: searchNew(); break;
            case 11: addTpChoice(); break;
            case 12: deleteWhere("حذف المشفّرة", c -> Db.chScr(c)); break;
            case 13: deleteDuplicates(); break;
            case 14: sortChannels(0); break;
            case 15: cleanNames(); break;
            case 16: aboutDlg(); break;
            case 17: receiverPreview(); break;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Logos.shutdown(); // no logo downloads keep running after the app closes
    }

    void downloadLogos() {
        final Set<String> urls = new LinkedHashSet<>();
        int total = 0, matched = 0;
        for (List<byte[]> l : new List[]{db.tv, db.radio}) for (byte[] c : l) {
            total++;
            String u = Logos.urlFor(this, Db.chName(c));
            if (u != null) { matched++; urls.add(u); }
        }
        if (urls.isEmpty()) { toast("لا توجد صور مطابقة لأسماء القنوات"); return; }
        final int fm = matched, ft = total;
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMessage("جاري تحميل صور القنوات (يحتاج إنترنت)");
        pd.setMax(urls.size());
        pd.setCancelable(true);
        pd.show();
        final boolean[] stop = {false};
        pd.setOnCancelListener(d -> stop[0] = true);
        Thread lt = new Thread(() -> {
            int ok = 0, fail = 0, i = 0;
            for (String u : urls) {
                if (stop[0] || Logos.stopAll || Thread.currentThread().isInterrupted()) break;
                if (Logos.fetch(this, u)) ok++; else fail++;
                i++;
                final int fi = i;
                runOnUiThread(() -> pd.setProgress(fi));
                if (ok == 0 && fail >= 5) break;
            }
            final int fok = ok, ffail = fail;
            final boolean offline = ok == 0 && fail >= 5;
            runOnUiThread(() -> {
                pd.dismiss();
                if (offline) { new Dlg(this).setMessage("تعذّر التحميل. تأكد من اتصال الإنترنت ثم حاول مرة أخرى.").setPositiveButton("حسناً", null).show(); return; }
                new Dlg(this).setMessage("انتهى التحميل: " + fok + " صورة جاهزة" + (ffail > 0 ? "، وتعذّر " + ffail : "") + ".\nالقنوات المطابقة: " + fm + " من " + ft + ". الباقي يظهر بحرف أول بدل الصورة.").setPositiveButton("حسناً", null).show();
                if (adapter != null) adapter.notifyDataSetChanged();
            });
        });
        lt.setDaemon(true);
        lt.start();
    }

    void receiverPreview() {
        final List<byte[]> l = chs();
        if (l.isEmpty()) { toast("لا توجد قنوات"); return; }
        final Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout box = vbox();
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackgroundColor(0xFF0B1B4A);
        TextView head = tv("قائمة القنوات", 20, 0xFFFFFFFF, true);
        head.setGravity(Gravity.CENTER);
        head.setBackgroundColor(0xFF1A3A8F);
        head.setPadding(dp(10), dp(10), dp(10), dp(10));
        box.addView(head);
        TextView sub = tv("كل الأقمار   (معاينة تقريبية، شكل الريسيفر الفعلي قد يختلف)", 12, 0xFFB8C4F0, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(4), 0, dp(4));
        box.addView(sub);
        final int[] cur = {0};
        final TextView info = tv("", 14, 0xFFFFFFFF, true);
        final TextView sidT = tv("", 13, 0xFFFFD84D, true);
        final ListView lv = new ListView(this);
        lv.setDividerHeight(0);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return l.size(); }
            public Object getItem(int i) { return null; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup p) {
                LinearLayout r = hbox();
                r.setPadding(dp(12), dp(9), dp(12), dp(9));
                boolean on = i == cur[0];
                r.setBackgroundColor(on ? 0xFFFFD84D : (i % 2 == 0 ? 0xFF132A6B : 0xFF0F2259));
                int fg = on ? 0xFF111111 : 0xFFFFFFFF;
                r.addView(tv(String.format(Locale.US, "%04d", i + 1), 16, fg, true), new LinearLayout.LayoutParams(dp(56), -2));
                r.addView(tv("\uD83D\uDCFA", 14, fg, false), new LinearLayout.LayoutParams(dp(30), -2));
                TextView n = tv(Db.chName(l.get(i)), 17, fg, true);
                n.setSingleLine(true);
                r.addView(n, lp(0, -2, 1));
                return r;
            }
        };
        final Runnable upd = () -> {
            byte[] c = l.get(cur[0]);
            info.setText(Arab.clean(db.satOf(c)) + "    " + db.tpText(c));
            sidT.setText(String.format(Locale.US, "SID:%04X", Db.chSid(c)));
            ad.notifyDataSetChanged();
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> { cur[0] = i; upd.run(); });
        box.addView(lv, lp(-1, 0, 1));
        LinearLayout ft = vbox();
        ft.setBackgroundColor(0xFF1A3A8F);
        ft.setPadding(dp(12), dp(8), dp(12), dp(8));
        ft.addView(info);
        ft.addView(sidT);
        TextView cl = pill("إغلاق", true);
        cl.setOnClickListener(v -> d.dismiss());
        ft.addView(cl);
        box.addView(ft);
        d.setContentView(box);
        d.show();
        upd.run();
    }

    boolean monthly = false;

    // ---------- monthly update ----------
    int[] profile() {
        android.content.SharedPreferences p = getSharedPreferences("s", 0);
        return new int[]{p.getInt("pArab", 1), p.getInt("pKash", 0), p.getInt("pW", Math.min(maxLen, 20)), p.getInt("pSort", 0), p.getInt("pTest", 1), p.getInt("pAdult", 1)};
    }

    void saveProfile(int[] v) {
        getSharedPreferences("s", 0).edit().putInt("pArab", v[0]).putInt("pKash", v[1]).putInt("pW", v[2]).putInt("pSort", v[3]).putInt("pTest", v[4]).putInt("pAdult", v[5]).apply();
    }

    String applyProfile(int[] v) {
        pushUndo();
        int ar = 0, ka = 0, del = 0;
        int w = Math.min(v[2], Math.min(maxLen, 40));
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio)) {
            for (int i = 0; i < l.size(); i++) {
                byte[] c = l.get(i);
                String o = Db.chName(c), n = o;
                if (v[0] == 1) { String a = Arab.arabize(n); if (a != null) { n = a; } }
                if (v[1] == 1 && Tools.hasAr(n)) n = Tools.kashida(n, w, Math.min(maxLen, 40));
                if (!n.equals(o)) {
                    byte[] nc = db.withChannelName(c, n);
                    l.set(i, nc);
                    if (v[0] == 1 && !Tools.hasAr(o)) ar++; else ka++;
                }
            }
        }
        for (int k = 0; k < 2; k++) {
            List<byte[]> l = k == 0 ? db.tv : db.radio, keep = new ArrayList<>();
            for (byte[] c : l) {
                String nm = Db.chName(c);
                boolean rm = (v[4] == 1 && Arab.isTest(Arab.clean(nm))) || (v[5] == 1 && Arab.isAdult(nm));
                if (rm) del++; else keep.add(c);
            }
            if (k == 0) db.tv = keep; else db.radio = keep;
        }
        if (v[3] == 1) sortChannels(0); else if (v[3] == 2) sortChannels(1);
        sel.clear();
        refresh();
        return "تعريب " + ar + " | تطويل/تعديل " + ka + " | حذف " + del;
    }

    void monthlySheet() {
        final int[] v = profile();
        LinearLayout b = vbox();
        b.setPadding(dp(14), 0, dp(14), dp(8));
        TextView warn = tv("تنبيه: لم تُجرَّب نتيجة التطبيق على ريسيفر حقيقي، وجداول الترددات العامة قد لا تكون محدّثة. راجع كل شيء قبل نسخه للريسيفر.", 12, Theme.WARN_TXT, true);
        warn.setBackground(rr(Theme.WARN_BG, 10, 0));
        warn.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.addView(warn);
        b.addView(label("إعداداتي (تُحفظ للشهر القادم)"));
        final CheckBox cA = new CheckBox(this), cK = new CheckBox(this), cT = new CheckBox(this), cD = new CheckBox(this);
        cA.setText("تعريب الأسماء الإنجليزية"); cA.setChecked(v[0] == 1);
        cK.setText("تطويل موحّد للأسماء العربية"); cK.setChecked(v[1] == 1);
        cT.setText("حذف قنوات التجربة"); cT.setChecked(v[4] == 1);
        cD.setText("حذف القنوات الإباحية"); cD.setChecked(v[5] == 1);
        b.addView(cA); b.addView(cK);
        final TextView wv = pill("", false);
        b.addView(wv);
        final Runnable wu = () -> wv.setText("عرض التطويل: " + v[2] + "  (اضغط للتغيير)");
        wu.run();
        wv.setOnClickListener(x -> { int m = Math.min(maxLen, 40); v[2] = v[2] + 2 > m ? 10 : v[2] + 2; wu.run(); });
        b.addView(cT); b.addView(cD);
        final TextView sv = pill("", false);
        final String[] sn = {"بدون ترتيب", "ترتيب بالاسم", "ترتيب حسب الأقمار"};
        final Runnable su = () -> sv.setText("الترتيب: " + sn[v[3]] + "  (اضغط للتغيير)");
        su.run();
        sv.setOnClickListener(x -> { v[3] = (v[3] + 1) % 3; su.run(); });
        b.addView(sv);
        final Runnable rd = () -> { v[0] = cA.isChecked() ? 1 : 0; v[1] = cK.isChecked() ? 1 : 0; v[4] = cT.isChecked() ? 1 : 0; v[5] = cD.isChecked() ? 1 : 0; };
        final Dialog[] dlg = new Dialog[1];
        TextView s1 = pill("1) طبّق هذه الإعدادات على الملف المفتوح", true);
        s1.setOnClickListener(x -> { rd.run(); saveProfile(v); toast(applyProfile(v)); });
        TextView s2 = pill("2) ابحث عن ترددات جديدة (إنترنت)", true);
        s2.setOnClickListener(x -> { rd.run(); saveProfile(v); dlg[0].dismiss(); searchNew(); });
        TextView s3 = pill("3) احفظ كملف جديد", true);
        s3.setOnClickListener(x -> { rd.run(); saveProfile(v); monthly = true; dlg[0].dismiss(); exportSheet(); });
        { LinearLayout.LayoutParams q = lp(-1, -2, 0); q.topMargin = dp(8); b.addView(s1, q); }
        if (!(db instanceof GxDb)) { LinearLayout.LayoutParams q = lp(-1, -2, 0); q.topMargin = dp(8); b.addView(s2, q); }
        { LinearLayout.LayoutParams q = lp(-1, -2, 0); q.topMargin = dp(8); b.addView(s3, q); }
        b.addView(tv("الإعدادات تُحفظ تلقائياً عند الضغط على أي خطوة. الشهر القادم: افتح الملف الجديد، ثم الخطوات 1 و2 و3.", 12, Theme.MUT, false));
        ScrollView sc = new ScrollView(this);
        sc.addView(b);
        dlg[0] = sheet("تحديث شهري", "افتح الملف ثم اتبع الخطوات بالترتيب", sc, true, null, null);
    }

    void scanChecklist() {
        new Dlg(this).setTitle("بعد الحفظ: ماذا تفعل على الريسيفر")
            .setMessage("1) انسخ الملف الجديد إلى الريسيفر بالطريقة المعتادة.\n\n" +
                "2) شغّل مسح (Scan) على الريسيفر للترددات الجديدة التي أضفتها. معرّفات الصوت والفيديو (PID) تأتي من الريسيفر وليست من الملف.\n\n" +
                "3) راجع القنوات الجديدة وتأكد أنها تعمل.\n\n" +
                "4) احتفظ بنسخة احتياطية من الملف القديم.\n\n" +
                "تنبيه: لم يُتحقّق من قبول الريسيفر للملف على جهاز حقيقي، وجداول الترددات العامة قد لا تكون محدّثة.")
            .setPositiveButton("حسناً", null).show();
    }

    void addTpChoice() {
        new Dlg(this).setItems(new String[]{"إضافة تردد واحد", "لصق قائمة ترددات أو ملف نصي"}, (d, w) -> {
            if (w == 0) tpSheet(null, true); else importDlg();
        }).show();
    }

    // ---------- rows ----------
    View chRow(int i, View cv) {
        LinearLayout row;
        Object[] h;
        if (cv == null) {
            row = hbox();
            row.setPadding(dp(8), dp(4), dp(8), dp(4));
            CheckBox cb = new CheckBox(this);
            cb.setClickable(false);
            cb.setFocusable(false);
            row.addView(cb);
            LinearLayout chipBox = hbox();
            chipBox.setBackground(rr(Theme.PUR_L, 8, 0));
            TextView chip = tv("", 11, Theme.PUR, true);
            chip.setPadding(dp(8), dp(6), dp(4), dp(6));
            TextView hd = tv("\u22EE\u22EE", 14, Theme.PUR, true);
            hd.setPadding(dp(6), dp(6), dp(8), dp(6));
            hd.setOnTouchListener((v, ev) -> dragTouch(ev));
            chipBox.addView(chip);
            chipBox.addView(hd);
            row.addView(chipBox, lp(dp(92), -2, 0));
            ImageView logo = new ImageView(this);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(dp(44), dp(44));
            lgp.setMargins(dp(6), 0, dp(2), 0);
            row.addView(logo, lgp);
            LinearLayout col = vbox();
            col.setPadding(dp(8), 0, dp(8), 0);
            TextView t1 = tv("", 15, Theme.TXT, true);
            TextView tsat = tv("", 11, Theme.PUR, false);
            TextView t2 = tv("", 11, Theme.MUT, false);
            col.addView(t1);
            col.addView(tsat);
            col.addView(t2);
            row.addView(col, lp(0, -2, 1));
            TextView ed = tv("\u270E", 20, Theme.PUR, false);
            ed.setPadding(dp(8), dp(6), dp(8), dp(6));
            ed.setOnClickListener(v -> renameDlg((byte[]) v.getTag()));
            TextView del = tv("\uD83D\uDDD1", 18, Theme.RED, false);
            del.setPadding(dp(8), dp(6), dp(8), dp(6));
            del.setOnClickListener(v -> deleteOne((byte[]) v.getTag()));
            row.addView(ed);
            row.addView(del);
            h = new Object[]{cb, chip, t1, t2, ed, del, logo, tsat};
            row.setTag(h);
            row.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
        } else row = (LinearLayout) cv;
        h = (Object[]) row.getTag();
        byte[] c = shown.get(i);
        Integer n = pos.get(c);
        ((CheckBox) h[0]).setChecked(sel.contains(c));
        ((TextView) h[1]).setText(String.format(Locale.US, "%03d / %04d", i + 1, n == null ? 0 : n + 1));
        String nm = Db.chName(c);
        ((TextView) h[2]).setText(nm.isEmpty() ? "(بدون اسم)" : nm);
        Logos.into(this, (ImageView) h[6], nm);
        String fav = Db.chFav(c) != 0 ? " | " + Db.favName(Db.chFav(c)) : "";
        ((TextView) h[7]).setText("\u0627\u0644\u0642\u0645\u0631: " + Arab.clean(db.satOf(c)));
        ((TextView) h[3]).setText((Db.chScr(c) ? "CAS" : "FTA") + " | " + (Db.chHd(c) ? "HD" : "SD") + " | " + (mode == 1 ? "RADIO" : "TV") + fav
                + "  \u00B7  " + db.tpText(c));
        ((View) h[4]).setTag(c);
        ((View) h[5]).setTag(c);
        row.setBackgroundColor(c == dragItem ? Theme.PUR_L : (i % 2 == 0 ? Theme.CARD : Theme.CARD_ALT));
        return row;
    }

    View tpRow(int i, View cv) {
        LinearLayout row;
        Object[] h;
        if (cv == null) {
            row = hbox();
            row.setPadding(dp(8), dp(6), dp(8), dp(6));
            CheckBox cb = new CheckBox(this);
            cb.setClickable(false);
            cb.setFocusable(false);
            row.addView(cb);
            TextView chip = tv("", 11, Theme.PUR, true);
            chip.setBackground(rr(Theme.PUR_L, 8, 0));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, dp(6), 0, dp(6));
            row.addView(chip, lp(dp(70), -2, 0));
            LinearLayout col = vbox();
            col.setPadding(dp(8), 0, dp(8), 0);
            TextView t1 = tv("", 15, Theme.TXT, true);
            TextView t2 = tv("", 11, Theme.MUT, false);
            col.addView(t1);
            col.addView(t2);
            row.addView(col, lp(0, -2, 1));
            TextView ed = tv("\u270E", 20, Theme.PUR, false);
            ed.setPadding(dp(8), dp(6), dp(8), dp(6));
            ed.setOnClickListener(v -> tpSheet((byte[]) v.getTag(), false));
            TextView del = tv("\uD83D\uDDD1", 18, Theme.RED, false);
            del.setPadding(dp(8), dp(6), dp(8), dp(6));
            del.setOnClickListener(v -> deleteTp((byte[]) v.getTag()));
            row.addView(ed);
            row.addView(del);
            h = new Object[]{cb, chip, t1, t2, ed, del};
            row.setTag(h);
            row.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
        } else row = (LinearLayout) cv;
        h = (Object[]) row.getTag();
        byte[] t = shown.get(i);
        Integer n = pos.get(t);
        ((CheckBox) h[0]).setChecked(sel.contains(t));
        ((TextView) h[1]).setText("" + (n == null ? 0 : n + 1));
        ((TextView) h[2]).setText(Db.u16(t, 16) + " " + (Db.u8(t, 24) == 1 ? "H" : "V") + " " + Db.u16(t, 18));
        ((TextView) h[3]).setText(Arab.clean(db.satName(tpSat(t))) + "  \u00B7  " + (n == null ? 0 : chCountForTp(n)) + " قناة");
        ((View) h[4]).setTag(t);
        ((View) h[5]).setTag(t);
        row.setBackgroundColor(i % 2 == 0 ? Theme.CARD : Theme.CARD_ALT);
        return row;
    }

    // ---------- refresh ----------
    void refresh() {
        pos.clear();
        List<byte[]> all = cur();
        for (int i = 0; i < all.size(); i++) pos.put(all.get(i), i);
        sel.retainAll(pos.keySet());
        shown = new ArrayList<>();
        String q = Arab.clean(query).toLowerCase(Locale.ROOT);
        for (byte[] c : all) {
            if (mode == 2) {
                if (satFilter >= 0 && tpSat(c) != satFilter) continue;
                if (!q.isEmpty() && !(Db.u16(c, 16) + "").contains(q)) continue;
            } else {
                if (satFilter >= 0 && db.satIndexOf(c) != satFilter) continue;
                if (!q.isEmpty() && !Arab.clean(Db.chName(c)).toLowerCase(Locale.ROOT).contains(q)) continue;
                if (fScr == 1 && Db.chScr(c)) continue;
                if (fScr == 2 && !Db.chScr(c)) continue;
                if (fHd == 1 && !Db.chHd(c)) continue;
                if (fHd == 2 && Db.chHd(c)) continue;
                if (fFav >= 0 && Db.chFav(c) != fFav) continue;
            }
            shown.add(c);
        }
        for (int i = 0; i < 3; i++) {
            modeBtns[i].setBackground(i == mode ? rr(Theme.PUR, 10, 0) : null);
            modeBtns[i].setTextColor(i == mode ? 0xFFFFFFFF : Theme.PUR);
        }
        satBtn.setText(satFilter < 0 ? "كل الأقمار" : Arab.clean(db.satName(satFilter)));
        boolean fa = fScr != 0 || fHd != 0 || fFav >= 0;
        filterBtn.setBackground(rr(fa ? Theme.PUR : Theme.PUR_L, 12, 0));
        filterBtn.setTextColor(fa ? 0xFFFFFFFF : Theme.PUR);
        title.setText(fileName + (dirty ? "  \u2022 معدّل" : ""));
        fillStats();
        fillActions();
        adapter.notifyDataSetChanged();
        updateStatus();
    }

    void updateStatus() {
        selBar.setVisibility(sel.isEmpty() ? View.GONE : View.VISIBLE);
        selInfo.setText(sel.size() + " محدّد من " + shown.size());
        hdrCb.setChecked(!shown.isEmpty() && sel.containsAll(shown));
    }

    void pickSat() {
        final String[] names = new String[db.sats.size() + 1];
        names[0] = "كل الأقمار";
        for (int i = 0; i < db.sats.size(); i++) names[i + 1] = Arab.clean(db.satName(i)) + "  " + Tp.posString(db.sats.get(i)) + "  (" + chCountForSat(i) + ")";
        new Dlg(this).setTitle("اختر القمر").setItems(names, (d, w) -> {
            satFilter = w - 1;
            refresh();
        }).show();
    }

    void filterSheet() {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        final int[] v = {fScr, fHd};
        b.addView(label("نوع القناة"));
        b.addView(chips(new String[]{"الكل", "مجانية", "مشفّرة"}, v, 0, null));
        b.addView(label("الجودة"));
        b.addView(chips(new String[]{"الكل", "HD", "SD"}, v, 1, null));
        b.addView(label("المجموعة المفضلة"));
        String[] fn = new String[Db.FAV_NAME.length + 1];
        fn[0] = "الكل";
        for (int i = 0; i < Db.FAV_NAME.length; i++) fn[i + 1] = Db.FAV_NAME[i];
        final int[] fv = {fFav < 0 ? 0 : 1 + indexOfInt(Db.FAV_VAL, fFav)};
        b.addView(chips(fn, fv, 0, null));
        sheet("تصفية القنوات", "التصفية للعرض فقط ولا تغيّر الملف", b, false, "تطبيق", () -> {
            fScr = v[0]; fHd = v[1];
            fFav = fv[0] == 0 ? -1 : Db.FAV_VAL[fv[0] - 1];
            refresh();
            return true;
        });
    }

    int indexOfInt(int[] a, int x) { for (int i = 0; i < a.length; i++) if (a[i] == x) return i; return 0; }

    View chips(final String[] names, final int[] arr, final int idx, final OnPick cb) {
        final LinearLayout wrap = vbox();
        final List<TextView> tvs = new ArrayList<>();
        LinearLayout rowL = hbox();
        int per = 0;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView t = pill(names[i], false);
            t.setTextSize(13);
            t.setPadding(dp(8), dp(8), dp(8), dp(8));
            tvs.add(t);
            t.setOnClickListener(vv -> {
                arr[idx] = k;
                for (int j = 0; j < tvs.size(); j++) {
                    tvs.get(j).setBackground(rr(j == k ? Theme.PUR : Theme.PUR_L, 12, 0));
                    tvs.get(j).setTextColor(j == k ? 0xFFFFFFFF : Theme.PUR);
                }
                if (cb != null) cb.on(k);
            });
            if (per == 3) { wrap.addView(rowL); rowL = hbox(); per = 0; }
            LinearLayout.LayoutParams p = lp(0, -2, 1);
            p.setMargins(dp(3), dp(3), dp(3), dp(3));
            rowL.addView(t, p);
            per++;
        }
        wrap.addView(rowL);
        for (int j = 0; j < tvs.size(); j++) {
            tvs.get(j).setBackground(rr(j == arr[idx] ? Theme.PUR : Theme.PUR_L, 12, 0));
            tvs.get(j).setTextColor(j == arr[idx] ? 0xFFFFFFFF : Theme.PUR);
        }
        return wrap;
    }

    // ================= basic edits =================
    static String fixArabic(String s) { return s.replace('\u06CC', '\u064A').replace('\u06A9', '\u0643'); }

    void renameDlg(final byte[] c) {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        final EditText e = edit(Db.chName(c), "اسم القناة", InputType.TYPE_CLASS_TEXT);
        e.setSelectAllOnFocus(true);
        b.addView(e);
        final TextView cnt = tv("", 12, Theme.MUT, false);
        b.addView(cnt);
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int bb, int cc) { }
            public void onTextChanged(CharSequence s, int a, int bb, int cc) { }
            public void afterTextChanged(Editable x) {
                int n = Db.encode(fixArabic(x.toString()), 1000).length;
                cnt.setText(n + " من 41 (الزائد يُقصّ)");
            }
        });
        sheet("تعديل اسم القناة", "الحد الأقصى حوالي 40 حرفاً", b, false, "حفظ", () -> {
            pushUndo();
            String was = Db.chName(c);
            String now = fixArabic(e.getText().toString().trim());
            // every hand edit is a lesson: remember the Latin name and the Arabic he typed for it
            if (!was.equals(now) && Arab.looksArabic(now) && !Arab.looksArabic(was)) Learned.put(this, was, now);
            List<byte[]> l = indexOf(db.tv, c) >= 0 ? db.tv : db.radio;
            replaceIn(l, c, db.withChannelName(c, now));
            refresh();
            return true;
        });
    }

    void deleteOne(byte[] c) {
        pushUndo();
        List<byte[]> l = indexOf(db.tv, c) >= 0 ? db.tv : db.radio;
        int i = indexOf(l, c);
        if (i >= 0) l.remove(i);
        sel.remove(c);
        refresh();
        toast("تم الحذف (تراجع من \u21B6)");
    }

    void favDlg() {
        final List<byte[]> s = selected();
        if (s.isEmpty() || mode == 2) { toast("حدّد قنوات أولاً"); return; }
        new Dlg(this).setTitle("المجموعة المفضلة").setItems(Db.FAV_NAME, (d, w) -> {
            pushUndo();
            for (byte[] c : s) replaceIn(chs(), c, Db.withFav(c, Db.FAV_VAL[w]));
            refresh();
        }).show();
    }

    void deleteSel() {
        List<byte[]> s = selected();
        if (s.isEmpty()) { toast("حدّد عناصر أولاً"); return; }
        if (mode == 2) { deleteTpConfirm(s); return; }
        confirmDelete(s, "حذف المحدّد");
    }

    void confirmDelete(final List<byte[]> s, String ttl) {
        if (s.isEmpty()) { toast("لا يوجد شيء للحذف"); return; }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (byte[] c : s) {
            if (n++ >= 40) { sb.append("...\n"); break; }
            sb.append(Arab.clean(Db.chName(c))).append('\n');
        }
        new Dlg(this).setTitle(ttl + ": " + s.size() + " قناة؟").setMessage(sb.toString())
            .setPositiveButton("حذف", (d, w) -> {
                pushUndo();
                Set<byte[]> rm = Collections.newSetFromMap(new IdentityHashMap<byte[], Boolean>());
                rm.addAll(s);
                List<byte[]> keep = new ArrayList<>();
                for (byte[] c : chs()) if (!rm.contains(c)) keep.add(c);
                if (mode == 1) db.radio = keep; else db.tv = keep;
                sel.clear();
                refresh();
                toast("تم الحذف، يمكنك التراجع");
            }).setNegativeButton("إلغاء", null).show();
    }

    void deleteWhere(String ttl, Pred p) {
        if (mode == 2) mode = 0;
        List<byte[]> r = new ArrayList<>();
        for (byte[] c : chs()) if (p.t(c)) r.add(c);
        confirmDelete(r, ttl + (mode == 1 ? " (راديو)" : " (تلفزيون)"));
    }

    void deleteDuplicates() {
        if (mode == 2) mode = 0;
        List<byte[]> r = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (byte[] c : chs()) {
            String k = Arab.clean(Db.chName(c)).toLowerCase(Locale.ROOT) + "|" + Db.chSid(c) + "|" + Db.u16(c, 48) + "|" + Db.u16(c, 50) + "|" + Db.chTp(c);
            if (!seen.add(k)) r.add(c);
        }
        confirmDelete(r, "حذف المكرّر");
    }

    void clearFavs() {
        int n = 0;
        for (byte[] c : db.tv) if (Db.chFav(c) != 0) n++;
        for (byte[] c : db.radio) if (Db.chFav(c) != 0) n++;
        if (n == 0) { toast("لا توجد مفضلات"); return; }
        new Dlg(this).setTitle("إلغاء كل المفضلات؟").setMessage(n + " قناة لها مجموعة مفضلة")
            .setPositiveButton("إلغاء الكل", (d, w) -> {
                pushUndo();
                for (int i = 0; i < db.tv.size(); i++) if (Db.chFav(db.tv.get(i)) != 0) db.tv.set(i, Db.withFav(db.tv.get(i), 0));
                for (int i = 0; i < db.radio.size(); i++) if (Db.chFav(db.radio.get(i)) != 0) db.radio.set(i, Db.withFav(db.radio.get(i), 0));
                sel.clear();
                refresh();
            }).setNegativeButton("رجوع", null).show();
    }

    void cleanNames() {
        pushUndo();
        int n = 0;
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio))
            for (int i = 0; i < l.size(); i++) {
                byte[] c = l.get(i);
                String o = Db.chName(c), nn = Arab.clean(o);
                if (!o.equals(nn)) { l.set(i, db.withChannelName(c, nn)); n++; }
            }
        sel.clear();
        refresh();
        toast(n + " اسم تم تنظيفه");
    }

    void beautifyAll() {
        pushUndo();
        int n = 0;
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio))
            for (int i = 0; i < l.size(); i++) {
                byte[] c = l.get(i);
                String o = Db.chName(c), nn = Tools.beautify(o);
                if (!o.equals(nn)) { l.set(i, db.withChannelName(c, nn)); n++; }
            }
        sel.clear();
        refresh();
        toast("التنسيق: " + n + " اسم (مسافات، حروف كبيرة، رموز)");
    }

    void sortChannels(final int how) {
        if (mode == 2) mode = 0;
        pushUndo();
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio)) {
            if (how == 0) Collections.sort(l, (a, b) -> Arab.clean(Db.chName(a)).compareToIgnoreCase(Arab.clean(Db.chName(b))));
            else Collections.sort(l, (a, b) -> {
                int x = db.satIndexOf(a), y = db.satIndexOf(b);
                if (x != y) return x < y ? -1 : 1;
                return Integer.compare(Db.chTp(a), Db.chTp(b));
            });
        }
        refresh();
        toast(how == 0 ? "تم الترتيب بالاسم (تلفزيون وراديو)" : "تم الترتيب حسب قائمة الأقمار (تلفزيون وراديو)");
    }

    void moveDlg() {
        final List<byte[]> s = selected();
        if (s.isEmpty() || mode == 2) { toast("حدّد قنوات أولاً"); return; }
        String[] it = {"خطوة للأعلى", "خطوة للأسفل", "إلى أول القائمة", "إلى آخر القائمة", "إلى رقم محدّد..."};
        new Dlg(this).setTitle("تحريك " + s.size() + " قناة").setItems(it, (d, w) -> {
            if (w == 4) { askPos(); return; }
            pushUndo();
            List<byte[]> l = cur();
            if (w == 0) {
                for (int i = 1; i < l.size(); i++)
                    if (sel.contains(l.get(i)) && !sel.contains(l.get(i - 1))) Collections.swap(l, i, i - 1);
            } else if (w == 1) {
                for (int i = l.size() - 2; i >= 0; i--)
                    if (sel.contains(l.get(i)) && !sel.contains(l.get(i + 1))) Collections.swap(l, i, i + 1);
            } else moveTo(w == 2 ? 0 : Integer.MAX_VALUE);
            refresh();
        }).show();
    }

    void moveTo(int p) {
        List<byte[]> l = cur();
        List<byte[]> mv = new ArrayList<>(), rest = new ArrayList<>();
        for (byte[] c : l) (sel.contains(c) ? mv : rest).add(c);
        if (p > rest.size()) p = rest.size();
        if (p < 0) p = 0;
        rest.addAll(p, mv);
        l.clear();
        l.addAll(rest);
    }

    void askPos() {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        final EditText e = edit("", "الرقم (1 = الأول)", InputType.TYPE_CLASS_NUMBER);
        b.addView(e);
        sheet("نقل إلى موضع", "اكتب رقم الموضع الجديد", b, false, "نقل", () -> {
            try {
                int p = Integer.parseInt(e.getText().toString().trim()) - 1;
                pushUndo();
                moveTo(p);
                refresh();
                return true;
            } catch (Exception x) { toast("رقم غير صحيح"); return false; }
        });
    }

    // ---------- drag ----------
    byte[] dragItem = null;

    boolean dragTouch(MotionEvent ev) {
        int a = ev.getActionMasked();
        int[] loc = new int[2];
        list.getLocationOnScreen(loc);
        int y = (int) ev.getRawY() - loc[1];
        if (a == MotionEvent.ACTION_DOWN) {
            if (satFilter >= 0 || !Arab.clean(query).isEmpty() || fScr != 0 || fHd != 0 || fFav >= 0) {
                toast("للسحب: ألغِ البحث والتصفية وفلتر القمر أولاً");
                return true;
            }
            int p = list.pointToPosition(list.getWidth() / 2, y) - list.getHeaderViewsCount();
            if (p < 0 || p >= shown.size()) return true;
            dragItem = shown.get(p);
            pushUndo();
            list.requestDisallowInterceptTouchEvent(true);
            adapter.notifyDataSetChanged();
            return true;
        }
        if (dragItem == null) return true;
        if (a == MotionEvent.ACTION_MOVE) {
            int p = list.pointToPosition(list.getWidth() / 2, y) - list.getHeaderViewsCount();
            List<byte[]> l = cur();
            int from = indexOf(l, dragItem);
            if (p >= 0 && from >= 0 && p != from && p < l.size()) {
                l.remove(from);
                l.add(p, dragItem);
                shown = new ArrayList<>(l);
                pos.clear();
                for (int i = 0; i < l.size(); i++) pos.put(l.get(i), i);
                adapter.notifyDataSetChanged();
            }
            if (y < dp(60)) list.smoothScrollBy(-dp(40), 30);
            else if (y > list.getHeight() - dp(60)) list.smoothScrollBy(dp(40), 30);
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            dragItem = null;
            refresh();
        }
        return true;
    }

    // ================= auto arabize sheet =================
    void arabizeSheet() {
        final List<Object[]> cand = new ArrayList<>();
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio))
            for (byte[] c : l) {
                String a = Arab.arabize(Db.chName(c));
                if (a != null && !a.equals(Db.chName(c))) cand.add(new Object[]{l, c, a});
            }
        if (cand.isEmpty()) { toast("لا توجد أسماء إنجليزية معروفة في القاموس"); return; }
        final int[] kw = {Math.min(maxLen, Math.min(40, RemoteConfig.i("arabize.tatweel_max", 20)))};
        final boolean[] kon = {RemoteConfig.b("arabize.tatweel_default", Arab.TATWEEL_DEFAULT)};
        // tatweel is a preview only: the name written to the file is always the plain arabized text
        final java.util.function.Function<String, String> fin = a -> kon[0] ? Tools.kashida(a, kw[0], Math.min(maxLen, 40)) : a;
        final boolean[] ck = new boolean[cand.size()];
        Arrays.fill(ck, true);
        ListView lv = new ListView(this);
        lv.setDividerHeight(0);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return cand.size(); }
            public Object getItem(int i) { return null; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup p) {
                LinearLayout r = hbox();
                r.setPadding(dp(12), dp(8), dp(12), dp(8));
                CheckBox cb = new CheckBox(MainActivity.this);
                cb.setChecked(ck[i]);
                cb.setClickable(false);
                r.addView(cb);
                LinearLayout col = vbox();
                col.setPadding(dp(8), 0, 0, 0);
                byte[] c = (byte[]) cand.get(i)[1];
                col.addView(tv("الحالي: " + Arab.clean(Db.chName(c)), 12, Theme.MUT, false));
                TextView nw = tv(fin.apply((String) cand.get(i)[2]), 16, Theme.GRN, true);
                nw.setBackground(rr(Theme.GRN_L, 8, 0));
                nw.setPadding(dp(8), dp(4), dp(8), dp(4));
                col.addView(nw);
                col.addView(tv("\u0627\u0644\u0642\u0645\u0631: " + Arab.clean(db.satOf(c)), 11, Theme.PUR, false));
                col.addView(tv(db.tpText(c) + "  V:" + (Db.u16(c, 56) & 0x1FFF) + " A:" + (Db.u16(c, 64) & 0x1FFF), 10, Theme.MUT, false));
                r.addView(col, lp(0, -2, 1));
                return r;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> { ck[i] = !ck[i]; ad.notifyDataSetChanged(); });
        LinearLayout b = vbox();
        LinearLayout top = hbox();
        top.setPadding(dp(12), 0, dp(12), dp(4));
        top.addView(tv(cand.size() + " اسم قابل للتعريب", 13, Theme.TXT, true), lp(0, -2, 1));
        TextView all = pill("تحديد الكل", false);
        all.setTextSize(12);
        all.setOnClickListener(v -> { Arrays.fill(ck, true); ad.notifyDataSetChanged(); });
        TextView none = pill("إلغاء", false);
        none.setTextSize(12);
        none.setOnClickListener(v -> { Arrays.fill(ck, false); ad.notifyDataSetChanged(); });
        top.addView(all);
        top.addView(none);
        b.addView(top);
        LinearLayout kb = hbox();
        kb.setPadding(dp(12), 0, dp(12), dp(6));
        final TextView kT = pill("", true), kW = pill("", false);
        kT.setTextSize(12); kW.setTextSize(12);
        final Runnable kUp = () -> {
            kT.setText(kon[0] ? "التطويل (معاينة): مفعّل" : "التطويل: متوقف");
            kW.setText("العرض: " + kw[0]);
            kW.setVisibility(kon[0] ? View.VISIBLE : View.GONE);
            ad.notifyDataSetChanged();
        };
        kT.setOnClickListener(v -> { kon[0] = !kon[0]; kUp.run(); });
        kW.setOnClickListener(v -> { int m = Math.min(maxLen, 40); kw[0] = kw[0] + 2 > m ? 10 : kw[0] + 2; kUp.run(); });
        kb.addView(kT);
        kb.addView(kW);
        b.addView(kb);
        kUp.run();
        b.addView(lv, lp(-1, 0, 1));
        sheet("التعريب التلقائي", "من القاموس المدمج، المطابقة قبل الحفظ • من تعديلاتك: " + Learned.count(), b, true, "تطبيق التعريب على المحدد", () -> {
            pushUndo();
            int n = 0;
            for (int i = 0; i < cand.size(); i++) {
                if (!ck[i]) continue;
                @SuppressWarnings("unchecked") List<byte[]> l = (List<byte[]>) cand.get(i)[0];
                byte[] c = (byte[]) cand.get(i)[1];
                replaceIn(l, c, db.withChannelName(c, (String) cand.get(i)[2]));
                n++;
            }
            refresh();
            toast("تم تعريب " + n + " قناة");
            return true;
        });
    }

    // ================= kashida sheet =================
    void kashidaSheet() {
        final int[] md = {0};
        final int[] rel = {38};
        final int[] fix = {Math.min(maxLen, 20)};
        final int[] wid = {RemoteConfig.i("arabize.width_target", 70)};
        final int[] sampleOff = {0};
        final List<byte[]> ar = new ArrayList<>();
        final List<List<byte[]>> lists = new ArrayList<>();
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio))
            for (byte[] c : l) if (Tools.hasAr(Db.chName(c))) { ar.add(c); lists.add(l); }
        if (ar.isEmpty()) { toast("لا توجد أسماء عربية"); return; }
        final int fmax = Math.max(2, Math.min(maxLen, 40));

        LinearLayout b = vbox();
        b.setPadding(dp(14), 0, dp(14), dp(8));
        LinearLayout st = hbox();
        final TextView sAff = tv("0", 18, Theme.PUR, true);
        TextView[] sv = {tv("" + ar.size(), 18, Theme.PUR, true), sAff, tv("" + maxLen, 18, Theme.PUR, true)};
        String[] sl = {"القنوات العربية", "المتأثرة", "الحد الأقصى"};
        for (int i = 0; i < 3; i++) {
            LinearLayout c = vbox();
            c.setGravity(Gravity.CENTER);
            c.setBackground(rr(Theme.PUR_L, 12, 0));
            c.setPadding(dp(4), dp(8), dp(4), dp(8));
            c.addView(sv[i]);
            c.addView(tv(sl[i], 11, Theme.MUT, false));
            LinearLayout.LayoutParams p = lp(0, -2, 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            st.addView(c, p);
        }
        b.addView(st);
        b.addView(label("نمط التطويل"));
        final TextView ctl = tv("", 12, Theme.MUT, false);
        final SeekBar sb = new SeekBar(this);
        final TextView ctlVal = tv("", 14, Theme.PUR, true);
        final LinearLayout sampleBox = vbox();
        final TextView[] applyBtn = new TextView[1];
        final Runnable[] upd = new Runnable[1];
        b.addView(chips(new String[]{"نسبي (×)", "طول ثابت", "عرض ثابت", "إزالة التطويل"}, md, 0, k -> {
            if (k == 0) { sb.setMax(30); sb.setProgress(rel[0] - 10); }
            else if (k == 1) { sb.setMax(fmax - 1); sb.setProgress(fix[0] - 1); }
            else if (k == 2) { sb.setMax(120); sb.setProgress(Math.max(0, Math.min(120, wid[0] - 20))); }
            sb.setVisibility(k == 3 ? View.GONE : View.VISIBLE);
            ctlVal.setVisibility(k == 3 ? View.GONE : View.VISIBLE);
            upd[0].run();
        }));
        b.addView(ctlVal);
        b.addView(sb);
        b.addView(ctl);
        LinearLayout sh = hbox();
        sh.setPadding(0, dp(10), 0, dp(4));
        sh.addView(tv("معاينة مباشرة (عيّنة)", 14, Theme.TXT, true), lp(0, -2, 1));
        TextView chg = pill("تغيير العيّنة", false);
        chg.setTextSize(12);
        chg.setOnClickListener(v -> { sampleOff[0] += 5; upd[0].run(); });
        sh.addView(chg);
        b.addView(sh);
        b.addView(sampleBox);
        sb.setMax(30);
        sb.setProgress(rel[0] - 10);
        final int[] affected = {0};
        upd[0] = () -> {
            if (md[0] == 0) ctlVal.setText(String.format(Locale.US, "درجة التطويل لكل اسم: %.1fx", rel[0] / 10.0));
            else if (md[0] == 1) ctlVal.setText("الطول الثابت: " + fix[0] + " حرفاً (من 1 إلى " + fmax + ")");
            else if (md[0] == 2) ctlVal.setText("العرض الثابت: " + wid[0] + " وحدة عرض تقريبية");
            ctl.setText(md[0] == 3 ? "سيتم حذف كل حروف التطويل (ـ) من الأسماء العربية."
                    : md[0] == 2 ? "بيحسب عرض كل حرف على شاشة الريسيفر (تقريبي) ويمط لحد ما العرض يتساوى. حرّك لحد ما تشوف المعاينة متساوية."
                    : "الأسماء الأطول من الهدف لا تُقصّ، والتطويل لا يتجاوز " + Math.min(maxLen, 40) + " حرفاً.");
            int aff = 0;
            for (byte[] c : ar) if (!newKashida(Db.chName(c), md[0], rel[0], fix[0], wid[0]).equals(Db.chName(c))) aff++;
            affected[0] = aff;
            sAff.setText("" + aff);
            if (applyBtn[0] != null) applyBtn[0].setText("تطبيق على " + aff);
            sampleBox.removeAllViews();
            for (int i = 0; i < 5; i++) {
                byte[] c = ar.get((sampleOff[0] + i * 7) % ar.size());
                String o = Db.chName(c), n = newKashida(o, md[0], rel[0], fix[0], wid[0]);
                LinearLayout r = hbox();
                r.setPadding(0, dp(3), 0, dp(3));
                String uo = md[0] == 2 ? "  (" + Tools.widthOf(o) + ")" : "  (" + o.length() + ")";
                String un = md[0] == 2 ? "  (" + Tools.widthOf(n) + ")" : "  (" + n.length() + ")";
                r.addView(tv(o + uo, 13, Theme.MUT, false), lp(0, -2, 1));
                r.addView(tv(n + un, 14, Theme.PUR, true), lp(0, -2, 1));
                sampleBox.addView(r);
            }
        };
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (md[0] == 0) rel[0] = p + 10; else if (md[0] == 1) fix[0] = p + 1; else wid[0] = p + 20;
                upd[0].run();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        ScrollView sv2 = new ScrollView(this);
        sv2.addView(b);
        sheet("التطويل العربي وتوحيد أطوال الأسماء", "معاينة فورية قبل التطبيق", sv2, true, "تطبيق", () -> {
            pushUndo();
            int n = 0;
            for (int i = 0; i < ar.size(); i++) {
                byte[] c = ar.get(i);
                String o = Db.chName(c), nn = newKashida(o, md[0], rel[0], fix[0], wid[0]);
                if (!nn.equals(o)) { replaceIn(lists.get(i), c, db.withChannelName(c, nn)); n++; }
            }
            refresh();
            toast("تم تعديل " + n + " اسم");
            return true;
        });
        upd[0].run();
    }

    String newKashida(String s, int md, int rel, int fix, int wid) {
        if (!Tools.hasAr(s)) return s;
        if (md == 3) return Tools.strip(s);
        if (md == 2) return Tools.kashidaWidth(s, wid, Math.min(maxLen, 40));
        int len = Tools.strip(s).length();
        int target = md == 0 ? (int) Math.round(len * rel / 10.0) : fix;
        return Tools.kashida(s, target, Math.min(maxLen, 40));
    }

    // ================= categories sheet =================
    void catSheet() {
        final List<Tools.Cat> cl = new ArrayList<>(cats);
        final boolean[] setFav = {false};
        final String[] filt = {""};
        final LinearLayout body = vbox();
        final TextView prev = tv("", 13, Theme.TXT, true);
        final LinearLayout listBox = vbox();
        final Runnable[] upd = new Runnable[1];
        upd[0] = () -> {
            List<byte[]> l = chs();
            int[] cnt = new int[cl.size()];
            int un = 0;
            for (byte[] c : l) { int k = Tools.classify(cl, Db.chName(c)); if (k < 0) un++; else cnt[k]++; }
            prev.setText("معاينة (" + (mode == 1 ? "راديو" : "تلفزيون") + "): مطابق " + (l.size() - un) + "  |  غير مطابق " + un + ". لا تغيير حتى تضغط تطبيق.");
            listBox.removeAllViews();
            for (int i = 0; i < cl.size(); i++) {
                final int k = i;
                final Tools.Cat c = cl.get(i);
                if (!filt[0].isEmpty() && !c.name.contains(filt[0])) continue;
                LinearLayout r = hbox();
                r.setBackground(rr(Theme.FIELD, 12, 0));
                r.setPadding(dp(8), dp(6), dp(8), dp(6));
                CheckBox cb = new CheckBox(this);
                cb.setChecked(c.on);
                cb.setOnClickListener(v -> { c.on = ((CheckBox) v).isChecked(); upd[0].run(); });
                r.addView(cb);
                LinearLayout col = vbox();
                col.addView(tv((i + 1) + ". " + c.name, 15, Theme.TXT, true));
                col.addView(tv(cnt[i] + " قناة", 11, Theme.MUT, false));
                r.addView(col, lp(0, -2, 1));
                TextView up = tv("\u25B2", 18, Theme.PUR, true);
                up.setPadding(dp(12), dp(6), dp(12), dp(6));
                up.setOnClickListener(v -> { if (k > 0) { Collections.swap(cl, k, k - 1); upd[0].run(); } });
                TextView dn = tv("\u25BC", 18, Theme.PUR, true);
                dn.setPadding(dp(12), dp(6), dp(12), dp(6));
                dn.setOnClickListener(v -> { if (k < cl.size() - 1) { Collections.swap(cl, k, k + 1); upd[0].run(); } });
                r.addView(up);
                r.addView(dn);
                LinearLayout.LayoutParams rp = lp(-1, -2, 0);
                rp.topMargin = dp(5);
                listBox.addView(r, rp);
            }
        };
        body.setPadding(dp(14), 0, dp(14), dp(8));
        final EditText se = edit("", "ابحث عن تصنيف", InputType.TYPE_CLASS_TEXT);
        se.setSingleLine();
        se.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { filt[0] = e.toString().trim(); upd[0].run(); }
        });
        body.addView(se);
        LinearLayout bt = hbox();
        bt.setPadding(0, dp(6), 0, dp(6));
        TextView en = pill("تفعيل الكل", false);
        en.setTextSize(12);
        en.setOnClickListener(v -> { for (Tools.Cat c : cl) c.on = true; upd[0].run(); });
        TextView dis = pill("تعطيل الكل", false);
        dis.setTextSize(12);
        dis.setOnClickListener(v -> { for (Tools.Cat c : cl) c.on = false; upd[0].run(); });
        bt.addView(en);
        bt.addView(dis);
        body.addView(bt);
        body.addView(prev);
        final CheckBox fc = new CheckBox(this);
        fc.setText("تعيين المجموعة المفضلة تلقائياً (أخبار، رياضة، أطفال، أفلام، موسيقى، علوم)");
        fc.setTextSize(12);
        fc.setOnClickListener(v -> setFav[0] = fc.isChecked());
        body.addView(fc);
        body.addView(listBox);
        body.addView(tv("التصنيف بالكلمات المفتاحية في اسم القناة. غير المطابق يأتي في الآخر بترتيبه الحالي.", 11, Theme.MUT, false));
        upd[0].run();
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        sheet("ترتيب حسب التصنيفات", "حسب أولوية التصنيفات أدناه", sv, true, "تطبيق الترتيب", () -> {
            cats = cl;
            pushUndo();
            final Map<byte[], Integer> kmap = new IdentityHashMap<>();
            for (byte[] c : chs()) {
                int k = Tools.classify(cl, Db.chName(c));
                kmap.put(c, k < 0 ? 9999 : k);
            }
            List<byte[]> l = chs();
            Collections.sort(l, (a, b2) -> Integer.compare(kmap.get(a), kmap.get(b2)));
            if (setFav[0]) {
                for (int i = 0; i < l.size(); i++) {
                    int k = kmap.get(l.get(i));
                    if (k != 9999 && cl.get(k).fav != 0) l.set(i, Db.withFav(l.get(i), cl.get(k).fav));
                }
            }
            sel.clear();
            refresh();
            toast("تم الترتيب حسب التصنيفات");
            return true;
        });
    }

    // ================= match with another file =================
    static String key(byte[] c) { return Db.u16(c, 50) + "|" + Db.u16(c, 48) + "|" + Db.u16(c, 46); }

    void matchSheet(final Db other, String oname) {
        final Map<String, byte[]> map = new HashMap<>();
        final Map<byte[], Integer> oidx = new IdentityHashMap<>();
        List<byte[]> oall = new ArrayList<>(other.tv);
        oall.addAll(other.radio);
        for (int i = 0; i < oall.size(); i++) {
            map.put(key(oall.get(i)), oall.get(i));
            oidx.put(oall.get(i), i);
        }
        int m = 0, tot = db.tv.size() + db.radio.size();
        for (List<byte[]> l : Arrays.asList(db.tv, db.radio))
            for (byte[] c : l) if (map.containsKey(key(c))) m++;
        LinearLayout b = vbox();
        b.setPadding(dp(14), 0, dp(14), dp(8));
        b.addView(tv("الملف الآخر: " + oname, 13, Theme.TXT, true));
        b.addView(tv("القنوات: " + oall.size() + "  |  مطابقة مع الملف الحالي: " + m + " من " + tot + " (بمعرّف الشبكة والخدمة)", 12, Theme.MUT, false));
        final CheckBox cn = new CheckBox(this), co = new CheckBox(this), cf = new CheckBox(this);
        cn.setText("نسخ أسماء القنوات المطابقة"); cn.setChecked(true);
        co.setText("ترتيب القنوات مثل الملف الآخر (غير المطابق في الآخر)"); co.setChecked(true);
        cf.setText("نسخ المجموعة المفضلة"); cf.setChecked(false);
        b.addView(cn); b.addView(co); b.addView(cf);
        sheet("المطابقة لملف آخر", "لا يتغيّر الملف الآخر ولا الأصلي", b, false, "تطبيق", () -> {
            pushUndo();
            for (int li = 0; li < 2; li++) {
                List<byte[]> l = li == 0 ? db.tv : db.radio;
                for (int i = 0; i < l.size(); i++) {
                    byte[] c = l.get(i);
                    byte[] o = map.get(key(c));
                    if (o == null) continue;
                    byte[] n = c;
                    if (cn.isChecked()) n = db.withChannelName(n, Db.chName(o));
                    if (cf.isChecked()) n = Db.withFav(n, Db.chFav(o));
                    l.set(i, n);
                }
                if (co.isChecked()) {
                    final Map<byte[], Integer> keyIdx = new IdentityHashMap<>();
                    for (byte[] c : l) {
                        byte[] o = map.get(key(c));
                        keyIdx.put(c, o == null ? Integer.MAX_VALUE : oidx.get(o));
                    }
                    Collections.sort(l, (x, y) -> Integer.compare(keyIdx.get(x), keyIdx.get(y)));
                }
            }
            sel.clear();
            refresh();
            toast("تمت المطابقة");
            return true;
        });
    }

    // ================= satellites =================
    void satsSheet() {
        final LinearLayout box = vbox();
        box.setPadding(dp(14), 0, dp(14), dp(8));
        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            for (int i = 0; i < db.sats.size(); i++) {
                final int k = i;
                byte[] s = db.sats.get(i);
                LinearLayout r = hbox();
                r.setBackground(rr(Theme.FIELD, 12, 0));
                r.setPadding(dp(8), dp(8), dp(8), dp(8));
                TextView n = tv(String.format(Locale.US, "%02d", i + 1), 12, Theme.PUR, true);
                n.setBackground(rr(Theme.PUR_L, 8, 0));
                n.setGravity(Gravity.CENTER);
                r.addView(n, new LinearLayout.LayoutParams(dp(36), dp(30)));
                LinearLayout col = vbox();
                col.setPadding(dp(10), 0, dp(6), 0);
                col.addView(tv(Arab.clean(Db.decode(s, 4, 20)), 15, Theme.TXT, true));
                col.addView(tv(Tp.posString(s) + "  \u00B7  " + chCountForSat(i) + " قناة", 11, Theme.MUT, false));
                r.addView(col, lp(0, -2, 1));
                TextView mv = tv("\u21C5", 20, Theme.PUR, true);
                mv.setPadding(dp(10), dp(4), dp(10), dp(4));
                mv.setOnClickListener(v -> satMoveSheet(k, fill[0]));
                TextView ed = tv("\u270E", 20, Theme.PUR, false);
                ed.setPadding(dp(10), dp(4), dp(10), dp(4));
                ed.setOnClickListener(v -> satEditSheet(k, fill[0]));
                r.addView(mv);
                r.addView(ed);
                LinearLayout.LayoutParams rp = lp(-1, -2, 0);
                rp.topMargin = dp(5);
                box.addView(r, rp);
            }
        };
        fill[0].run();
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        LinearLayout wrap = vbox();
        TextView fr = pill("بحث واستبدال في أسماء الأقمار", false);
        fr.setOnClickListener(v -> satReplaceSheet(fill[0]));
        LinearLayout.LayoutParams fp = lp(-1, -2, 0);
        fp.setMargins(dp(14), 0, dp(14), dp(6));
        wrap.addView(fr, fp);
        wrap.addView(sv, lp(-1, 0, 1));
        sheet("الأقمار الصناعية", "تعديل بيانات القمر أو تغيير ترتيبه", wrap, true, null, null);
    }

    static String replaceSatText(String name, String find, String rep) {
        String base = Tools.strip(name);
        StringBuilder rx = new StringBuilder();
        for (int i = 0; i < find.length(); i++) {
            char ch = find.charAt(i);
            if (ch == '\u0640' || Character.isWhitespace(ch)) continue;
            if (rx.length() > 0) rx.append("[\\u0640\\s]*");
            rx.append(java.util.regex.Pattern.quote(String.valueOf(ch)));
        }
        if (rx.length() == 0) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(rx.toString()).matcher(base);
        if (!m.find()) return null;
        return base.substring(0, m.start()) + rep + base.substring(m.end());
    }

    void satReplaceSheet(final Runnable done) {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        b.addView(label("ابحث عن"));
        final EditText f = edit("", "الاسم الحالي", InputType.TYPE_CLASS_TEXT);
        b.addView(f);
        b.addView(label("استبدل بـ"));
        final EditText r = edit("نايل سات", "الاسم الجديد", InputType.TYPE_CLASS_TEXT);
        b.addView(r);
        final TextView pv = tv("", 13, Theme.TXT, false);
        pv.setPadding(0, dp(10), 0, 0);
        b.addView(pv);
        final Runnable upd = () -> {
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (int i = 0; i < db.sats.size(); i++) {
                String o = Db.decode(db.sats.get(i), 4, 20);
                String nn = replaceSatText(o, fixArabic(f.getText().toString().trim()), fixArabic(r.getText().toString().trim()));
                if (nn != null) { n++; sb.append(i + 1).append(": ").append(Arab.clean(o)).append("  \u2190  ").append(nn).append('\n'); }
            }
            pv.setText(n == 0 ? "لا توجد أقمار مطابقة" : n + " قمر مطابق (التغيير لا يحدث قبل التأكيد):\n" + sb);
        };
        TextWatcher tw = new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int x, int y, int z) { }
            public void onTextChanged(CharSequence a, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { upd.run(); }
        };
        f.addTextChangedListener(tw);
        r.addTextChangedListener(tw);
        upd.run();
        sheet("بحث واستبدال في الأقمار", "يغيّر أسماء الأقمار فقط، لا القنوات. يُحفظ في ملف جديد", b, false, "تطبيق", () -> {
            String fs = fixArabic(f.getText().toString().trim()), rs = fixArabic(r.getText().toString().trim());
            if (fs.isEmpty() || rs.isEmpty()) { toast("اكتب الاسمين"); return false; }
            int n = 0;
            pushUndo();
            for (int i = 0; i < db.sats.size(); i++) {
                byte[] o = db.sats.get(i);
                String nn = replaceSatText(Db.decode(o, 4, 20), fs, rs);
                if (nn == null) continue;
                byte[] c = o.clone();
                Arrays.fill(c, 4, 24, (byte) 0);
                byte[] e = Db.encode(nn, db.nameFirst ? 16 : 20);
                System.arraycopy(e, 0, c, 4, e.length);
                db.sats.set(i, c);
                n++;
            }
            dirty = true;
            done.run();
            refresh();
            toast(n == 0 ? "لا توجد مطابقات" : "تم تغيير " + n + " قمر (احفظ كملف جديد)");
            return true;
        });
    }

    void satMoveSheet(final int k, final Runnable done) {
        byte[] s = db.sats.get(k);
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        b.addView(tv("الترتيب الحالي: " + (k + 1), 14, Theme.TXT, false));
        b.addView(tv("اسم القمر: " + Arab.clean(Db.decode(s, 4, 20)), 14, Theme.TXT, false));
        b.addView(tv("الموقع المداري: " + Tp.posString(s), 14, Theme.TXT, false));
        b.addView(tv("عدد القنوات: " + chCountForSat(k), 14, Theme.TXT, false));
        b.addView(label("الترتيب الجديد (1 إلى " + db.sats.size() + ")"));
        final EditText e = edit("", "رقم", InputType.TYPE_CLASS_NUMBER);
        b.addView(e);
        sheet("تغيير ترتيب القمر", "تُحدَّث الترددات والقنوات تلقائياً", b, false, "تأكيد النقل", () -> {
            int np;
            try { np = Integer.parseInt(e.getText().toString().trim()) - 1; } catch (Exception x) { toast("رقم غير صحيح"); return false; }
            if (np < 0 || np >= db.sats.size()) { toast("خارج النطاق"); return false; }
            moveSat(k, np);
            done.run();
            refresh();
            toast("تم نقل القمر");
            return true;
        });
    }

    void moveSat(int from, int to) {
        pushUndo();
        int n = db.sats.size();
        List<Integer> ol = new ArrayList<>();
        for (int i = 0; i < n; i++) ol.add(i);
        Integer mv = ol.remove(from);
        ol.add(to, mv);
        int[] newIdx = new int[n];
        List<byte[]> ns = new ArrayList<>();
        for (int i = 0; i < n; i++) { ns.add(db.sats.get(ol.get(i))); newIdx[ol.get(i)] = i; }
        db.sats = ns;
        List<byte[]> nt = new ArrayList<>();
        for (byte[] t : db.tps) {
            byte[] c = t.clone();
            int o = Db.u16(c, 20);
            if (o < n) Db.w16(c, 20, newIdx[o]);
            nt.add(c);
        }
        db.tps = nt;
        if (satFilter >= 0 && satFilter < n) satFilter = newIdx[satFilter];
        sel.clear();
    }

    void satEditSheet(final int k, final Runnable done) {
        byte[] s = db.sats.get(k);
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        b.addView(label("اسم القمر الصناعي"));
        final EditText nm = edit(Arab.clean(Db.decode(s, 4, 20)), "الاسم", InputType.TYPE_CLASS_TEXT);
        b.addView(nm);
        b.addView(label("الموقع المداري (درجات)"));
        final EditText ps = edit(String.format(Locale.US, "%.1f", Db.u32(s, 24) / 10.0), "مثال 7.0", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        b.addView(ps);
        b.addView(label("الاتجاه"));
        final int[] dir = {(s[0] & 0x10) != 0 ? 1 : 0};
        b.addView(chips(new String[]{"شرق E", "غرب W"}, dir, 0, null));
        b.addView(label("LNB منخفض / عالٍ (MHz)"));
        LinearLayout lr = hbox();
        final EditText lo = edit("" + Db.u16(s, 28), "LNB1", InputType.TYPE_CLASS_NUMBER);
        final EditText hi = edit("" + Db.u16(s, 30), "LNB2", InputType.TYPE_CLASS_NUMBER);
        lr.addView(lo, lp(0, -2, 1));
        lr.addView(hi, lp(0, -2, 1));
        b.addView(lr);
        sheet("تعديل بيانات القمر", "يُحفظ في ملف جديد", b, false, "حفظ", () -> {
            try {
                double p = Double.parseDouble(ps.getText().toString().trim());
                if (p < 0 || p > 180) throw new Exception();
                pushUndo();
                byte[] n = db.sats.get(k).clone();
                Arrays.fill(n, 4, 24, (byte) 0);
                byte[] e = Db.encode(fixArabic(nm.getText().toString().trim()), db.nameFirst ? 16 : 20);
                System.arraycopy(e, 0, n, 4, e.length);
                Db.w32(n, 24, Math.round(p * 10));
                n[0] = (byte) (dir[0] == 1 ? (n[0] | 0x10) : (n[0] & ~0x10));
                Db.w16(n, 28, Integer.parseInt(lo.getText().toString().trim()));
                Db.w16(n, 30, Integer.parseInt(hi.getText().toString().trim()));
                db.sats.set(k, n);
                done.run();
                refresh();
                return true;
            } catch (Exception x) { toast("تحقق من القيم"); return false; }
        });
    }

    // ================= transponders =================
    void tpSheet(final byte[] t, final boolean add) {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        final int[] sat = {t == null ? Math.max(0, satFilter) : tpSat(t)};
        final int[] pol = {t == null ? 1 : (Db.u8(t, 24) == 1 ? 0 : 1)};
        b.addView(label("القمر الصناعي"));
        final TextView sb = tv("", 15, Theme.TXT, true);
        sb.setBackground(rr(Theme.FIELD, 10, Theme.LINE));
        sb.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.addView(sb);
        final TextView pv = tv("", 13, Theme.PUR, true);
        b.addView(label("المعاينة"));
        b.addView(pv);
        b.addView(label("التردد (MHz)"));
        final EditText fr = edit(t == null ? "" : "" + Db.u16(t, 16), "مثال 11727", InputType.TYPE_CLASS_NUMBER);
        b.addView(fr);
        b.addView(label("معدل الرمز (kS/s)"));
        final EditText sr = edit(t == null ? "27500" : "" + Db.u16(t, 18), "مثال 27500", InputType.TYPE_CLASS_NUMBER);
        b.addView(sr);
        b.addView(label("الاستقطاب"));
        final Runnable[] up = new Runnable[1];
        b.addView(chips(new String[]{"أفقي H", "عمودي V"}, pol, 0, k -> up[0].run()));
        up[0] = () -> {
            sb.setText(db.sats.isEmpty() ? "-" : Arab.clean(db.satName(sat[0])) + "  " + Tp.posString(db.sats.get(sat[0])) + "  \u25BE");
            pv.setText(fr.getText() + " MHz \u00B7 " + (pol[0] == 0 ? "H" : "V") + " \u00B7 " + sr.getText());
        };
        TextWatcher tw = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int bb, int c) { }
            public void onTextChanged(CharSequence s, int a, int bb, int c) { }
            public void afterTextChanged(Editable e) { up[0].run(); }
        };
        fr.addTextChangedListener(tw);
        sr.addTextChangedListener(tw);
        sb.setOnClickListener(v -> {
            String[] names = new String[db.sats.size()];
            for (int i = 0; i < names.length; i++) names[i] = Arab.clean(db.satName(i)) + "  " + Tp.posString(db.sats.get(i));
            new Dlg(this).setTitle("اختر القمر").setItems(names, (d, w) -> { sat[0] = w; up[0].run(); }).show();
        });
        up[0].run();
        sheet(t == null ? "إضافة تردد" : "تعديل بيانات التردد", "تأكد من القيم قبل الحفظ", b, false, "حفظ التعديلات", () -> {
            try {
                int f = Integer.parseInt(fr.getText().toString().trim()), s = Integer.parseInt(sr.getText().toString().trim());
                if (f < 3000 || f > 15000 || s < 500 || s > 60000) throw new Exception();
                pushUndo();
                if (t == null) {
                    Tp x = new Tp();
                    x.freq = f; x.sr = s; x.h = pol[0] == 0;
                    Tp.addTo(db, sat[0], x);
                } else {
                    byte[] n = t.clone();
                    Db.w16(n, 16, f); Db.w16(n, 18, s); Db.w16(n, 20, sat[0]);
                    n[24] = (byte) (pol[0] == 0 ? 1 : 0);
                    replaceIn(db.tps, t, n);
                }
                refresh();
                return true;
            } catch (Exception x) { toast("تحقق من التردد ومعدل الرمز"); return false; }
        });
    }

    void deleteTp(byte[] t) {
        List<byte[]> l = new ArrayList<>();
        l.add(t);
        deleteTpConfirm(l);
    }

    void deleteTpConfirm(final List<byte[]> ts) {
        final Set<Integer> rm = new HashSet<>();
        for (byte[] t : ts) { int i = indexOf(db.tps, t); if (i >= 0) rm.add(i); }
        int nc = 0;
        for (int i : rm) nc += chCountForTp(i);
        new Dlg(this).setTitle("حذف " + rm.size() + " تردد؟")
            .setMessage(nc > 0 ? "سيتم حذف " + nc + " قناة عليها أيضاً." : "لا توجد قنوات عليها.")
            .setPositiveButton("حذف", (d, w) -> {
                pushUndo();
                int n = db.tps.size();
                int[] map = new int[n];
                List<byte[]> nt = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    if (rm.contains(i)) { map[i] = -1; continue; }
                    map[i] = nt.size();
                    nt.add(db.tps.get(i));
                }
                for (int li = 0; li < 2; li++) {
                    List<byte[]> l = li == 0 ? db.tv : db.radio;
                    List<byte[]> nl = new ArrayList<>();
                    for (byte[] c : l) {
                        int o = Db.chTp(c);
                        if (o >= n) { nl.add(c); continue; }
                        if (map[o] < 0) continue;
                        if (map[o] == o) { nl.add(c); continue; }
                        byte[] cc = c.clone();
                        Db.w16(cc, 44, map[o]);
                        nl.add(cc);
                    }
                    if (li == 0) db.tv = nl; else db.radio = nl;
                }
                db.tps = nt;
                sel.clear();
                refresh();
                toast("تم الحذف، يمكنك التراجع");
            }).setNegativeButton("إلغاء", null).show();
    }

    void searchNew() {
        if (db.sats.isEmpty()) { toast("لا توجد أقمار في الملف"); return; }
        final List<Integer> sats = new ArrayList<>();
        if (satFilter >= 0) sats.add(satFilter);
        else for (int i = 0; i < db.sats.size(); i++) sats.add(i);
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage("جاري البحث عن الترددات (يحتاج إنترنت)...");
        pd.setCancelable(false);
        pd.show();
        Thread st = new Thread(() -> {
            final List<Object[]> found = new ArrayList<>();
            String err = null;
            try {
                String json = Tp.cached(getFilesDir(), "list.json", Tp.LIST, 7L * 86400000);
                List<String> all = Tp.listFiles(json);
                if (all.isEmpty()) throw new IOException("قائمة الأقمار فارغة");
                int noFiles = 0;
                for (int si : sats) {
                    String ps = Tp.posString(db.sats.get(si));
                    List<String> fs = Tp.filesNear(all, ps);
                    if (fs.isEmpty()) { noFiles++; continue; }
                    Map<String, Tp> merged = new LinkedHashMap<>();
                    for (String f : fs) {
                        String txt;
                        try { txt = Tp.cached(getFilesDir(), "f_" + f, Tp.BASE + Tp.enc(f), 7L * 86400000); }
                        catch (IOException e) { continue; }
                        for (Tp t : Tp.parse(txt, f)) {
                            String k = t.freq + "" + t.h;
                            Tp o = merged.get(k);
                            if (o == null) merged.put(k, t);
                            else if (!t.names.isEmpty() && o.names.length() < 40 && !o.names.contains(t.names)) o.names += (o.names.isEmpty() ? "" : "، ") + t.names;
                        }
                    }
                    for (Tp t : merged.values()) if (!Tp.exists(db, si, t)) found.add(new Object[]{si, t});
                }
                if (noFiles > 0 && found.isEmpty()) err = "لم أجد جداول لهذه الأقمار (حسب موقعها في الملف)";
            } catch (Exception e) {
                err = "تعذّر الاتصال: " + e.getMessage();
            }
            final String ferr = err;
            runOnUiThread(() -> {
                pd.dismiss();
                if (found.isEmpty()) {
                    toast(ferr != null ? ferr : "لا توجد ترددات جديدة، ملفك مكتمل حسب القوائم");
                    return;
                }
                showFound(found);
            });
        });
        st.setDaemon(true);
        st.start();
    }

    void showFound(final List<Object[]> found) {
        final String[] items = new String[found.size()];
        final boolean[] chk = new boolean[found.size()];
        for (int i = 0; i < items.length; i++) {
            int si = (Integer) found.get(i)[0];
            Tp t = (Tp) found.get(i)[1];
            items[i] = Arab.clean(db.satName(si)) + "  " + t.text() + "\nمن جدول عام للموقع " + Tp.posString(db.sats.get(si)) + (t.src.isEmpty() ? "" : " (" + t.src + ")") + (t.names.isEmpty() ? "" : "\n" + t.names);
        }
        new Dlg(this).setTitle(found.size() + " تردد جديد حسب موقع القمر فقط (اسم القمر في ملفك لا يتغير). اختر ما تريد")
            .setMultiChoiceItems(items, chk, (d, w, c) -> chk[w] = c)
            .setPositiveButton("إضافة المحدد", (d, w) -> addFound(found, chk, false))
            .setNeutralButton("إضافة الكل", (d, w) -> addFound(found, chk, true))
            .setNegativeButton("إلغاء", null).show();
    }

    void addFound(List<Object[]> found, boolean[] chk, boolean all) {
        pushUndo();
        int n = 0;
        for (int i = 0; i < found.size(); i++) {
            if (!all && !chk[i]) continue;
            Tp.addTo(db, (Integer) found.get(i)[0], (Tp) found.get(i)[1]);
            n++;
        }
        if (n == 0) { undo.remove(undo.size() - 1); toast("لم تختر شيئاً"); return; }
        new Dlg(this).setTitle("تمت إضافة " + n + " تردد")
            .setMessage("القنوات الجديدة لا تظهر حتى تفعل مسح (Scan) على الريسيفر لهذه الترددات، لأن معرّفات الصوت والفيديو (PID) تأتي من المسح وليس من القوائم.\n\nاحفظ الملف ثم حمّله على الريسيفر.")
            .setPositiveButton("حسناً", null).show();
        refresh();
    }

    void importDlg() {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        final EditText e = edit("", "11727 H 30000\n11747 V 27500", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(5);
        e.setGravity(Gravity.TOP);
        e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        b.addView(e);
        TextView f = pill("أو اختر ملفاً نصياً", false);
        f.setOnClickListener(v -> pickFile(REQ_IMPORT));
        LinearLayout.LayoutParams fp = lp(-2, -2, 0);
        fp.topMargin = dp(8);
        b.addView(f, fp);
        sheet("إضافة ترددات", "كل سطر: تردد قطبية معدل الرمز", b, false, "تحليل", () -> {
            chooseSatFor(Tp.parseFree(e.getText().toString()));
            return true;
        });
    }

    void chooseSatFor(final List<Tp> tps) {
        if (tps.isEmpty()) { toast("لم أجد ترددات بالصيغة المطلوبة"); return; }
        final String[] names = new String[db.sats.size()];
        for (int i = 0; i < names.length; i++) names[i] = Arab.clean(db.satName(i)) + "  " + Tp.posString(db.sats.get(i));
        new Dlg(this).setTitle(tps.size() + " تردد: لأي قمر؟").setItems(names, (d, w) -> {
            List<Object[]> f = new ArrayList<>();
            for (Tp t : tps) if (!Tp.exists(db, w, t)) f.add(new Object[]{w, t});
            if (f.isEmpty()) { toast("كلها موجودة أصلاً"); return; }
            showFound(f);
        }).show();
    }

    // ================= settings / export / about =================
    void settingsSheet() {
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        b.addView(label("الحد الأقصى لطول اسم القناة (للتطويل العربي)"));
        final EditText e = edit("" + maxLen, "32", InputType.TYPE_CLASS_NUMBER);
        b.addView(e);
        b.addView(tv("القيمة بين 10 و 40 حرفاً. الافتراضي 32.", 11, Theme.MUT, false));
        sheet("الإعدادات", null, b, false, "حفظ", () -> {
            try {
                int v = Integer.parseInt(e.getText().toString().trim());
                if (v < 10 || v > 40) throw new Exception();
                maxLen = v;
                getSharedPreferences("s", 0).edit().putInt("maxLen", v).apply();
                return true;
            } catch (Exception x) { toast("القيمة بين 10 و 40"); return false; }
        });
    }

    void exportSheet() {
        byte[] out = db.write();
        boolean ok;
        try {
            Db chk = Db.parse(out);
            ok = chk.tv.size() == db.tv.size() && chk.radio.size() == db.radio.size() && chk.tps.size() == db.tps.size() && chk.sats.size() == db.sats.size();
        } catch (Exception e) { ok = false; }
        LinearLayout b = vbox();
        b.setPadding(dp(16), 0, dp(16), dp(8));
        b.addView(label("اسم الملف"));
        String def = "db_modified_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        final EditText e = edit(def, "اسم الملف", InputType.TYPE_CLASS_TEXT);
        b.addView(e);
        b.addView(tv("الامتداد: .bin", 11, Theme.MUT, false));
        TextView st = tv((ok ? "الملف سليم وجاهز للتصدير" : "تحذير: فشل فحص الملف") + "\nالحجم: " + out.length + " بايت\nتلفزيون " + db.tv.size() + "  راديو " + db.radio.size() + "  ترددات " + db.tps.size() + "  أقمار " + db.sats.size(), 13, ok ? Theme.GRN : Theme.RED, true);
        st.setBackground(rr(ok ? Theme.GRN_L : Theme.ERROR_BG, 12, 0));
        st.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams sp = lp(-1, -2, 0);
        sp.topMargin = dp(10);
        b.addView(st, sp);
        b.addView(tv("يُحفظ كملف جديد. الملف الأصلي لا يتغيّر.", 11, Theme.MUT, false));
        final boolean fok = ok;
        sheet("تصدير ملف BIN", "تحقق من الملف قبل الحفظ", b, false, "حفظ الملف", () -> {
            if (!fok) { toast("لن أحفظ ملفاً فاشلاً"); return false; }
            String n = e.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
            if (n.isEmpty()) n = "db_modified";
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/octet-stream");
            i.putExtra(Intent.EXTRA_TITLE, n + ".bin");
            startActivityForResult(i, REQ_SAVE);
            return true;
        });
    }

    static final String[] CREDIT = {"تم التصميم والبرمجة بواسطة"};

    View creditRow() {
        LinearLayout r = hbox();
        r.setGravity(Gravity.CENTER);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setPadding(dp(12), dp(12), dp(12), dp(12));
        r.setBackground(rr(Theme.PUR_L, 14, 0));
        LinearLayout col = vbox();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(tv(CREDIT[0], 12, Theme.MUT, false));
        TextView nm = tv("", 14, Theme.PUR, true);
        Brand.name(nm);
        nm.setGravity(Gravity.CENTER);
        col.addView(nm);
        TextView ph = tv("", 14, Theme.TXT, true);
        Brand.contact(ph);
        ph.setTextDirection(View.TEXT_DIRECTION_LTR);
        ph.setGravity(Gravity.CENTER);
        col.addView(ph);
        r.addView(col, lp(0, -2, 1));
        WaIcon wa = new WaIcon(this);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(dp(46), dp(46));
        wp.setMargins(dp(10), 0, 0, 0);
        wa.setOnClickListener(v -> whatsappChoices());
        r.addView(wa, wp);
        return r;
    }

    void whatsappChoices() {
        new Dlg(this).setTitle("اختر واتساب")
            .setItems(new String[]{"واتساب", "واتساب بزنس"}, (dialog, which) ->
                openWhatsApp(which == 0 ? "com.whatsapp" : "com.whatsapp.w4b"))
            .show();
    }

    void openWhatsApp(String packageName) {
        String url = "https://wa.me/" + Wa.number("01015421255");
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        view.setPackage(packageName);
        try { startActivity(view); return; } catch (Exception ignored) { }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { toast("تعذّر فتح واتساب"); }
    }

    void aboutDlg() {
        LinearLayout bx = vbox();
        bx.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bx.setPadding(dp(20), dp(10), dp(20), dp(6));
        TextView msg = tv(

            "محرر قنوات الريسيفر (صن بلص db15).\n\n" +
            "الحفظ يكون دائماً في ملف جديد، والأصلي لا يتغيّر. احتفظ بنسخة احتياطية قبل تجربة الملف على الريسيفر.\n\n" +
            "القنوات الجديدة تحتاج مسح (Scan) على الريسيفر نفسه لأن معرّفات الصوت والفيديو (PID) لا تأتي من قوائم الترددات.\n\n" +
            "الترتيب هنا هو ترتيب السجلات في الملف، وعرض الريسيفر لم يُتحقّق منه على جهاز.\n\n" +
            "إعدادات السيرفر: " + (RemoteConfig.version().isEmpty() ? "المدمجة" : "نسخة " + RemoteConfig.version()), 14, Theme.TXT, false);
        bx.addView(msg);
        LinearLayout.LayoutParams cp = lp(-1, -2, 0);
        cp.topMargin = dp(14);
        bx.addView(creditRow(), cp);
        ScrollView asv = new ScrollView(this);
        asv.addView(bx);
        new Dlg(this).setTitle("عن البرنامج").setView(asv).setPositiveButton("حسناً", null).show();
    }

    void leaveMainScreen() {
        if (homeShown) { finish(); return; }
        if (db != null) {
            Runnable leave = () -> { db = null; dirty = false; chipset = TYPES[0]; showHome(); };
            if (dirty) {
                new Dlg(this).setTitle("تعديلات غير محفوظة").setMessage("الرجوع للبداية بدون حفظ؟")
                    .setPositiveButton("رجوع", (d, w) -> leave.run())
                    .setNegativeButton("بقاء", null).show();
            } else leave.run();
            return;
        }
        if (!backStack.isEmpty()) { backStack.pop().run(); return; }
        gxWork = null;
        chipset = TYPES[0];
        showHome();
    }


    // ================= firmware download-only catalog =================
    String pendingFwFile;
    static final String FW_URL_PREFIX = "https://github.com/AhmedHassanAbdallah/Dish/releases/download/";

    void showSoftware() {
        homeShown = false;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        final LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        TextView t = tv("سوفتوير الأجهزة", 22, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView warn = tv("تنزيل فقط، التطبيق لا يعدّل هذه الملفات. اختر الملف المطابق لجهازك بالضبط. يحتاج إنترنت.", 14, Theme.WARN_TXT, false);
        warn.setPadding(0, dp(8), 0, dp(10));
        l.addView(warn);
        final TextView status = tv("جاري تحميل القائمة...", 14, Theme.MUT, false);
        l.addView(status);
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
        new Thread(() -> {
            org.json.JSONObject m = FileUpdate.fetchManifest(this);
            if (m == null) m = FileUpdate.cachedManifest(this);
            final org.json.JSONObject manifest = m;
            runOnUiThread(() -> {
                if (homeShown) return;
                status.setText("");
                org.json.JSONArray fw = manifest == null ? null : manifest.optJSONArray("firmware");
                if (fw == null || fw.length() == 0) {
                    status.setText("تعذر تحميل القائمة. تأكد من الإنترنت وحاول مرة ثانية.");
                    status.setTextColor(Theme.RED);
                    return;
                }
                buildSoftwareList(l, fw);
            });
        }).start();
    }

    void buildSoftwareList(LinearLayout l, org.json.JSONArray fw) {
        EditText search = new EditText(this);
        search.setHint("بحث باسم الجهاز أو الملف");
        search.setSingleLine(true);
        search.setBackground(rr(Theme.CARD, 12, Theme.LINE));
        search.setPadding(dp(12), dp(10), dp(12), dp(10));
        l.addView(search);
        final List<LinearLayout> boxes = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        Map<String, List<org.json.JSONObject>> groups = new LinkedHashMap<>();
        for (int i = 0; i < fw.length(); i++) {
            org.json.JSONObject e = fw.optJSONObject(i);
            if (e == null) continue;
            String g = e.optString("group", "أخرى");
            if (!groups.containsKey(g)) groups.put(g, new ArrayList<>());
            groups.get(g).add(e);
        }
        for (final Map.Entry<String, List<org.json.JSONObject>> g : groups.entrySet()) {
            LinearLayout txt = vbox();
            txt.setPadding(dp(12), dp(10), dp(12), dp(10));
            txt.addView(tv(g.getKey(), 15, Theme.PUR, true));
            txt.addView(tv(g.getValue().size() + " ملف", 12, Theme.GRN, false));
            LinearLayout wrap = hbox();
            wrap.addView(txt, lp(0, -2, 1));
            wrap.addView(new ThumbView(this), new LinearLayout.LayoutParams(dp(56), dp(56)));
            View cd = card(wrap);
            cd.setOnClickListener(v -> showSoftwareGroup(g.getKey(), g.getValue()));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(8);
            StringBuilder sb = new StringBuilder(g.getKey());
            for (org.json.JSONObject e : g.getValue()) sb.append(' ').append(e.optString("name")).append(' ').append(e.optString("sub", ""));
            LinearLayout box = vbox();
            box.addView(cd, cp);
            boxes.add(box); keys.add(sb.toString().toLowerCase()); l.addView(box);
        }
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                String q = ed.toString().trim().toLowerCase();
                for (int i = 0; i < boxes.size(); i++) boxes.get(i).setVisibility(q.isEmpty() || keys.get(i).contains(q) ? View.VISIBLE : View.GONE);
            }
        });
    }

    void showSoftwareGroup(String title, List<org.json.JSONObject> files) {
        homeShown = false;
        backStack.push(() -> showSoftware());
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        TextView t = tv(title, 20, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView back = pill("رجوع للقائمة", false);
        back.setOnClickListener(v -> leaveMainScreen());
        LinearLayout.LayoutParams bk = new LinearLayout.LayoutParams(-1, -2);
        bk.topMargin = dp(10); bk.bottomMargin = dp(6);
        l.addView(back, bk);
        for (final org.json.JSONObject e : files) {
            LinearLayout row = vbox();
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            String sub = e.optString("sub", "");
            if (!sub.isEmpty()) row.addView(tv(sub, 11, Theme.MUT, false));
            row.addView(tv(e.optString("name"), 14, Theme.PUR, true));
            long size = e.optLong("size", 0);
            String meta = String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0) + (e.optString("date").isEmpty() ? "" : " \u2022 " + e.optString("date"));
            TextView mt = tv(meta, 12, Theme.MUT, false);
            mt.setPadding(0, dp(2), 0, dp(4));
            row.addView(mt);
            if (recentDate(e.optString("date"))) addNewBadge(row, e.optString("date"));
            final TextView btn = pill("تنزيل", true);
            btn.setTextSize(13);
            btn.setOnClickListener(v -> downloadFirmware(e, btn));
            row.addView(btn, new LinearLayout.LayoutParams(-2, -2));
            View cd = card(row);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(8);
            l.addView(cd, cp);
        }
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    void downloadFirmware(final org.json.JSONObject e, final TextView btn) {
        final String url = e.optString("url");
        final String want = e.optString("sha256");
        final String name = e.optString("name").replaceAll("[^A-Za-z0-9._-]", "_");
        if (!url.startsWith(FW_URL_PREFIX) || want.isEmpty() || name.isEmpty()) { toast("ملف غير صالح"); return; }
        btn.setEnabled(false);
        btn.setText("جاري التنزيل...");
        new Thread(() -> {
            String err = null;
            java.io.File dest = null;
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "firmware");
                dir.mkdirs();
                dest = new java.io.File(dir, name);
                boolean have = false;
                if (dest.exists()) have = want.equalsIgnoreCase(FileUpdate.sha256(FileUpdate.read(dest)));
                if (!have) {
                    java.io.File tmp = new java.io.File(dir, name + ".tmp");
                    java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    con.setConnectTimeout(15000); con.setReadTimeout(30000); con.setInstanceFollowRedirects(true);
                    try {
                        if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
                        long total = con.getContentLengthLong();
                        try (InputStream in = con.getInputStream(); java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                            byte[] buf = new byte[65536]; int n; long got = 0; int last = -1;
                            while ((n = in.read(buf)) != -1) {
                                out.write(buf, 0, n); got += n;
                                if (got > 64L * 1024 * 1024) throw new Exception("ملف كبير جداً");
                                if (total > 0) {
                                    final int pct = (int) (got * 100 / total);
                                    if (pct != last) { last = pct; runOnUiThread(() -> btn.setText("جاري التنزيل " + pct + "%")); }
                                }
                            }
                        }
                    } finally { con.disconnect(); }
                    if (e.optLong("size", tmp.length()) != tmp.length()) { tmp.delete(); throw new Exception("حجم غير مطابق"); }
                    if (!want.equalsIgnoreCase(FileUpdate.sha256(FileUpdate.read(tmp)))) { tmp.delete(); throw new Exception("فشل التحقق من الملف"); }
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) { FileUpdate.copy(tmp, dest); tmp.delete(); }
                }
            } catch (java.net.UnknownHostException | java.net.SocketTimeoutException net) {
                err = "لا يوجد إنترنت";
            } catch (Exception ex) {
                err = ex.getMessage() == null ? "فشل التنزيل" : ex.getMessage();
            }
            final String fe = err; final java.io.File fd = dest;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                if (fe != null) { btn.setText("إعادة المحاولة"); toast(fe); return; }
                Proxy.bump(MainActivity.this, "dl.sw");
                btn.setText("حفظ على الجهاز");
                btn.setOnClickListener(v -> saveFirmware(fd, name));
                saveFirmware(fd, name);
            });
        }).start();
    }

    void saveFirmware(java.io.File f, String name) {
        if (tryDirectSave(f, name)) return;
        pendingFwFile = f.getAbsolutePath();
        new Dlg(this).setTitle("حفظ تلقائي في مجلد خاص")
            .setMessage("عشان يتحفظ الملف تلقائياً في مجلد SunplusEditor في الذاكرة الداخلية، فعّل «السماح بإدارة كل الملفات» من الشاشة اللي هتفتح (خطوة واحدة بس)، وبعدها كل ملف هيتحفظ لوحده. لو مش عايز، ممكن تختار المكان يدوياً.")
            .setPositiveButton("افتح الإعدادات", (d, w) -> askStorageAccess())
            .setNegativeButton("اختيار يدوي", (d, w) -> saveFirmwareManual(f, name))
            .show();
    }

    void saveFirmwareManual(java.io.File f, String name) {
        pendingFwFile = f.getAbsolutePath();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(intent, REQ_FW_SAVE);
    }

    /** Save straight into Internal storage/SunplusEditor when storage access allows it (user 51238659). */
    boolean tryDirectSave(java.io.File f, String name) {
        try {
            if (Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) return false;
            if (Build.VERSION.SDK_INT < 30 && Build.VERSION.SDK_INT >= 23
                    && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
            java.io.File dir = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "SunplusEditor");
            if (!dir.exists() && !dir.mkdirs()) return false;
            if (!dir.canWrite()) return false;
            java.io.File dest = new java.io.File(dir, name);
            FileUpdate.copy(f, dest);
            toast("اتحفظ في مجلد SunplusEditor في الذاكرة الداخلية");
            return true;
        } catch (Exception e) { return false; }
    }

    void askStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignored) { }
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } catch (Exception ignored) { }
        } else {
            try { requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 78); } catch (Exception ignored) { }
        }
    }

    // ================= receiver files (download only, from GitHub) =================
    static final String RCV_BASE = "https://raw.githubusercontent.com/AhmedHassanAbdallah/receiver-channel-files/main/";

    org.json.JSONObject loadReceivers() {
        java.io.File cache = new java.io.File(getFilesDir(), "rcv-index.json");
        try {
            java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(RCV_BASE + "receivers.json").openConnection();
            con.setConnectTimeout(15000); con.setReadTimeout(30000);
            try {
                if (con.getResponseCode() == 200) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    try (InputStream in = con.getInputStream()) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) != -1) { bo.write(b, 0, n); if (bo.size() > 8 * 1024 * 1024) throw new Exception("big"); } }
                    String s = new String(bo.toByteArray(), "UTF-8");
                    org.json.JSONObject o = new org.json.JSONObject(s);
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(cache)) { fo.write(bo.toByteArray()); }
                    return o;
                }
            } finally { con.disconnect(); }
        } catch (Exception ignored) { }
        try { if (cache.exists()) return new org.json.JSONObject(new String(FileUpdate.read(cache), "UTF-8")); } catch (Exception ignored) { }
        return null;
    }

    org.json.JSONObject rcvIndex;

    static final java.util.concurrent.ExecutorService THUMBS = java.util.concurrent.Executors.newFixedThreadPool(2);

    /** Small receiver picture from the repo, cached on the device (max ~800 files). */
    void loadThumb(final ThumbView iv, final String path) {
        THUMBS.execute(() -> {
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "rcv-img");
                dir.mkdirs();
                java.io.File f = new java.io.File(dir, path.replace("images/", ""));
                if (!f.exists() || f.length() == 0) {
                    byte[] b = FileUpdate.fetch(RCV_BASE + path, 300 * 1024);
                    java.io.File[] all = dir.listFiles();
                    if (all != null && all.length > 800) {
                        java.util.Arrays.sort(all, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
                        for (int i = 0; i < all.length - 700; i++) all[i].delete();
                    }
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(f)) { fo.write(b); }
                }
                final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) runOnUiThread(() -> iv.setBitmap(bm));
            } catch (Exception ignored) { }
        });
    }


    void showHisi() {
        homeShown = false;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        TextView t = tv("HiSilicon (هاي سليكون)", 22, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = tv("تحويل وتعديل ملفات قنوات هاي سليكون", 14, Theme.MUT, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(4), 0, dp(10));
        l.addView(sub);
        TextView edit = pill("تعديل ملف HiSilicon", true);
        edit.setOnClickListener(v -> { chipset = TYPES[hisiIndex()]; pickFile(REQ_OPEN); });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.setMargins(dp(10), 0, dp(10), dp(12));
        l.addView(edit, ep);
        TextView files = pill("ملفات HiSilicon جاهزة", false);
        files.setOnClickListener(v -> showReceivers(true));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.setMargins(dp(10), 0, dp(10), dp(12));
        l.addView(files, fp);
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    void showReceivers(final boolean hisiOnly) {
        homeShown = false;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        final LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        TextView t = tv(hisiOnly ? "ملفات HiSilicon" : "ملفات الريسيفرات", 22, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView warn = tv("تنزيل فقط. اختر ريسيفرك ثم أحدث ملف يطابق اللغة والقمر. يحتاج إنترنت. الملفات تُرفع تدريجياً.", 14, Theme.WARN_TXT, false);
        warn.setPadding(0, dp(8), 0, dp(10));
        l.addView(warn);
        final TextView status = tv("جاري تحميل القائمة...", 14, Theme.MUT, false);
        l.addView(status);
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
        new Thread(() -> {
            final org.json.JSONObject idx = loadReceivers();
            runOnUiThread(() -> {
                if (homeShown) return;
                if (idx == null) { status.setText("تعذر تحميل القائمة. تأكد من الإنترنت وحاول مرة ثانية."); status.setTextColor(Theme.RED); return; }
                rcvIndex = idx;
                status.setText("");
                buildReceiverList(l, idx, hisiOnly);
            });
        }).start();
    }

    static int upCount(org.json.JSONObject r) {
        org.json.JSONArray fs = r.optJSONArray("files");
        int n = 0;
        if (fs != null) for (int i = 0; i < fs.length(); i++) { org.json.JSONObject f = fs.optJSONObject(i); if (f != null && f.optBoolean("uploaded")) n++; }
        return n;
    }

    void buildReceiverList(LinearLayout l, org.json.JSONObject idx, boolean hisiOnly) {
        EditText search = new EditText(this);
        search.setHint("بحث باسم الريسيفر");
        search.setSingleLine(true);
        search.setBackground(rr(Theme.CARD, 12, Theme.LINE));
        search.setPadding(dp(12), dp(10), dp(12), dp(10));
        l.addView(search);
        final List<View> views = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        java.util.Iterator<String> it = idx.keys();
        while (it.hasNext()) ids.add(it.next());
        java.util.Collections.sort(ids, (a, b) -> { try { return Integer.parseInt(a) - Integer.parseInt(b); } catch (Exception e) { return a.compareTo(b); } });
        int shown = 0;
        for (final String id : ids) {
            final org.json.JSONObject r = idx.optJSONObject(id);
            if (r == null || upCount(r) == 0) continue;
            String name = r.optString("name");
            StringBuilder chips = new StringBuilder();
            org.json.JSONArray ch = r.optJSONArray("chips");
            if (ch != null) for (int i = 0; i < ch.length(); i++) if (!ch.optString(i).startsWith("+")) chips.append(chips.length() > 0 ? " • " : "").append(ch.optString(i));
            if (hisiOnly && !chips.toString().toLowerCase().matches("(?s).*(hisilicon|hi3\\d{3}).*")) continue;
            LinearLayout row = vbox();
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.addView(tv(name, 15, Theme.PUR, true));
            if (chips.length() > 0) row.addView(tv(chips.toString(), 12, Theme.MUT, false));
            row.addView(tv(upCount(r) + " ملف", 12, Theme.GRN, false));
            String imgPath = r.optString("img");
            LinearLayout wrap = hbox();
            wrap.addView(row, lp(0, -2, 1));
            ThumbView iv = new ThumbView(this);
            wrap.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));
            if (imgPath.matches("images/\\d+\\.webp")) loadThumb(iv, imgPath);
            View cd = card(wrap);
            cd.setOnClickListener(v -> showReceiverFiles(id, hisiOnly));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(8);
            l.addView(cd, cp);
            views.add(cd); keys.add((name + " " + chips).toLowerCase());
            shown++;
        }
        if (shown == 0) l.addView(tv("لا توجد ملفات مرفوعة لهذا القسم بعد.", 14, Theme.MUT, false));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                String q = ed.toString().trim().toLowerCase();
                for (int i = 0; i < views.size(); i++) views.get(i).setVisibility(q.isEmpty() || keys.get(i).contains(q) ? View.VISIBLE : View.GONE);
            }
        });
    }

    static String rcvTag(org.json.JSONObject f) {
        String t = f.optString("tag");
        if ("flash".equals(t)) return "نسخة فلاش كاملة، مش ملف قنوات";
        if ("chip".equals(t)) return "الشريحة قد لا تطابق";
        return "";
    }

    static String rcvLabel(org.json.JSONObject f) {
        String lang = f.optString("language");
        String a = "ar".equals(lang) ? "عربي" : "en".equals(lang) ? "إنجليزي" : "ar_en".equals(lang) ? "عربي + إنجليزي" : lang;
        String rel = f.optString("religion");
        String b = "islamic".equals(rel) ? "إسلامي" : "christian".equals(rel) ? "مسيحي" : "none".equals(rel) ? "بدون" : "";
        String sat = f.optString("sats");
        String c = "nilesat".equals(sat) ? "نايل سات" : "motor".equals(sat) ? "موتور" : "other".equals(sat) ? "أقمار أخرى" : "";
        StringBuilder sb = new StringBuilder(a);
        if (!b.isEmpty()) sb.append(" • ").append(b);
        if (!c.isEmpty()) sb.append(" • ").append(c);
        return sb.toString();
    }

    void showReceiverFiles(final String rid, final boolean hisiOnly) {
        homeShown = false;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        LinearLayout l = vbox();
        l.setPadding(dp(14), dp(18), dp(14), dp(24));
        org.json.JSONObject r = rcvIndex == null ? null : rcvIndex.optJSONObject(rid);
        if (r == null) { showReceivers(hisiOnly); return; }
        backStack.push(() -> showReceivers(hisiOnly));
        TextView t = tv(r.optString("name"), 20, Theme.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView back = pill("رجوع للقائمة", false);
        back.setOnClickListener(v -> leaveMainScreen());
        LinearLayout.LayoutParams bk = new LinearLayout.LayoutParams(-1, -2);
        bk.topMargin = dp(10); bk.bottomMargin = dp(6);
        l.addView(back, bk);
        TextView note = tv("الأحدث أولاً.", 12, Theme.MUT, false);
        l.addView(note);
        org.json.JSONArray fs = r.optJSONArray("files");
        for (int i = 0; fs != null && i < fs.length(); i++) {
            final org.json.JSONObject f = fs.optJSONObject(i);
            if (f == null || !f.optBoolean("uploaded")) continue;
            LinearLayout row = vbox();
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.addView(tv(rcvLabel(f), 14, Theme.PUR, true));
            if (RcvSync.isNew(this, f.optString("id"))) row.addView(tv("جديد", 12, Theme.GRN, true));
            final String tagLabel = rcvTag(f);
            if (!tagLabel.isEmpty()) row.addView(tv(tagLabel, 12, Theme.WARN_TXT, true));
            String meta = String.format(java.util.Locale.US, "%.0f KB", f.optLong("size") / 1024.0) + " • " + f.optString("d");
            TextView mt = tv(meta, 12, Theme.MUT, false);
            mt.setPadding(0, dp(2), 0, dp(4));
            row.addView(mt);
            final TextView btn = pill("تنزيل", true);
            btn.setTextSize(13);
            final boolean needsConfirm = !tagLabel.isEmpty() || "unverified".equals(f.optString("tag"));
            btn.setOnClickListener(v -> {
                if (!needsConfirm) { downloadReceiverFile(rid, f, btn); return; }
                new Dlg(this).setTitle(tagLabel.isEmpty() ? "قبل التنزيل" : tagLabel)
                    .setMessage("خُد نسخة احتياطية من ملف الريسيفر الأصلي الأول. الملف ده مضمون من صاحب الموقع، لكن التطبيق مافحصهوش." + ("flash".equals(f.optString("tag")) ? "\n\nده صورة فلاش كاملة، مش قنوات بس." : "") + ("chip".equals(f.optString("tag")) ? "\n\nتأكد إن نوع الشريحة يطابق ريسيفرك." : ""))
                    .setPositiveButton("نزّل", (d, w) -> downloadReceiverFile(rid, f, btn))
                    .setNegativeButton("إلغاء", null).show();
            });
            row.addView(btn, new LinearLayout.LayoutParams(-2, -2));
            View cd = card(row);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(8);
            l.addView(cd, cp);
        }
        sv.addView(l);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        scrollTopButton(root, sv);
    }

    void downloadReceiverFile(final String rid, final org.json.JSONObject f, final TextView btn) {
        final String fid = f.optString("id");
        if (!fid.matches("\\d+") || !rid.matches("\\d+")) { toast("ملف غير صالح"); return; }
        final String url = RCV_BASE + "files/" + fid + ".bin";
        final String want = f.optString("sha");
        final long size = f.optLong("size", -1);
        final String name = ("rcv" + rid + "_" + f.optString("d").replace("/", "-") + "_" + f.optString("language") + "_" + fid + ".bin").replaceAll("[^A-Za-z0-9._-]", "_");
        btn.setEnabled(false);
        btn.setText("جاري التنزيل...");
        new Thread(() -> {
            String err = null;
            java.io.File dest = null;
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "channel-files");
                dir.mkdirs();
                dest = new java.io.File(dir, name);
                java.io.File tmp = new java.io.File(dir, name + ".tmp");
                java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                con.setConnectTimeout(15000); con.setReadTimeout(30000); con.setInstanceFollowRedirects(true);
                try {
                    if (con.getResponseCode() != 200) throw new Exception("الملف غير متوفر بعد");
                    try (InputStream in = con.getInputStream(); java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        byte[] buf = new byte[65536]; int n; long got = 0;
                        while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); got += n; if (got > 32L * 1024 * 1024) throw new Exception("ملف كبير جداً"); }
                    }
                } finally { con.disconnect(); }
                if (size >= 0 && size != tmp.length()) { tmp.delete(); throw new Exception("حجم غير مطابق"); }
                if (!want.isEmpty() && !want.equalsIgnoreCase(FileUpdate.sha256(FileUpdate.read(tmp)))) { tmp.delete(); throw new Exception("فشل التحقق من الملف"); }
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest)) { FileUpdate.copy(tmp, dest); tmp.delete(); }
            } catch (java.net.UnknownHostException | java.net.SocketTimeoutException net) {
                err = "لا يوجد إنترنت";
            } catch (Exception ex) {
                err = ex.getMessage() == null ? "فشل التنزيل" : ex.getMessage();
            }
            final String fe = err; final java.io.File fd = dest;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                if (fe != null) { btn.setText("إعادة المحاولة"); toast(fe); return; }
                Proxy.bump(MainActivity.this, "dl.rcv");
                btn.setText("حفظ على الجهاز");
                btn.setOnClickListener(v -> saveFirmware(fd, name));
                saveFirmware(fd, name);
            });
        }).start();
    }

    @Override
    public void onBackPressed() { leaveMainScreen(); }
}
