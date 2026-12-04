package com.ezaza.sunedit;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.media.MediaPlayer;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.GeomagneticField;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rough dish aiming aid. Uses the phone compass and tilt. No signal strength is measured.
 * All screen texts come from config.json "dish.*" with built-in Arabic fallbacks.
 * Not tested on a device.
 */
public class DishActivity extends Activity implements SensorEventListener {
    List<DishMath.Sat> sats = new ArrayList<DishMath.Sat>();
    int satIdx = 0;
    Double lat, lon;
    SharedPreferences sp;
    SensorManager sm;
    float[] rot = new float[9];
    float[] rv = new float[5];
    boolean haveRot = false;
    double phoneAz = Double.NaN, phoneEl = Double.NaN, decl = 0;
    TextView tvInfo, tvGuide, tvLoc, tvSat;
    Arrow arrow;
    TextToSpeech tts;
    boolean ttsOk = false, speak = true;
    long lastSpeak = 0;
    String lastHint = "";
    FrameLayout camBox;
    CamView cam;
    DishMath.Look look;
    boolean lnbMode = false;
    double lnbTilt = Double.NaN;
    TextView stepBtn, tvStep;

    /** Downloads recorded voice clips listed in config "dish.voice" ([{file, url, sha256?}]) into files/voice. Missing only, https only. */
    void fetchVoice() {
        final Object o = RemoteConfig.at("dish.voice");
        if (!(o instanceof JSONArray)) return;
        new Thread(() -> {
            java.io.File dir = new java.io.File(getFilesDir(), "voice");
            dir.mkdirs();
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length() && i < 40; i++) {
                JSONObject j = a.optJSONObject(i);
                if (j == null) continue;
                String f = j.optString("file", ""), url = j.optString("url", "");
                if (!f.matches("[a-z0-9]+\\\\.ogg") || !url.startsWith("https://")) continue;
                java.io.File out = new java.io.File(dir, f);
                if (out.exists() && out.length() > 0) continue;
                try {
                    java.net.URL u = new java.net.URL(url);
                    javax.net.ssl.HttpsURLConnection c = (javax.net.ssl.HttpsURLConnection) u.openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(20000);
                    if (c.getResponseCode() != 200) { c.disconnect(); continue; }
                    try (java.io.InputStream in = c.getInputStream(); java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                        byte[] buf = new byte[8192]; int n;
                        while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
                    } finally { c.disconnect(); }
                    String want = j.optString("sha256", "");
                    if (!want.isEmpty()) {
                        try {
                            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                            java.io.InputStream in = new java.io.FileInputStream(out);
                            byte[] buf = new byte[8192]; int n;
                            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
                            in.close();
                            StringBuilder sb = new StringBuilder();
                            for (byte b2 : md.digest()) sb.append(String.format("%02x", b2));
                            if (!want.equalsIgnoreCase(sb.toString())) out.delete();
                        } catch (Exception e) { out.delete(); }
                    }
                } catch (Exception e) { out.delete(); }
            }
        }, "dish-voice").start();
    }

    String t(String k, String fb) { return RemoteConfig.s("dish." + k, fb); }
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        Theme.applyWindow(this);
        sp = getSharedPreferences("s", MODE_PRIVATE);
        loadSats();
        satIdx = Math.min(sp.getInt("dish_sat", 0), sats.size() - 1);
        if (sp.contains("dish_lat") && sp.contains("dish_lon")) {
            lat = (double) sp.getFloat("dish_lat", 0); lon = (double) sp.getFloat("dish_lon", 0);
        }
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        tts = new TextToSpeech(this, st -> {
            if (st == TextToSpeech.SUCCESS) {
                int r = tts.setLanguage(new Locale("ar"));
                ttsOk = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });
        build();
        refresh();
        fetchVoice();
    }

    void loadSats() {
        sats.clear();
        Object o = RemoteConfig.at("dish.sats");
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length() && i < 60; i++) {
                JSONObject j = a.optJSONObject(i);
                if (j == null) continue;
                String n = j.optString("name", "");
                double d = j.optDouble("lon", Double.NaN);
                if (n.length() == 0 || n.length() > 40 || Double.isNaN(d) || d < -180 || d > 180) continue;
                sats.add(new DishMath.Sat(n, d));
            }
        }
        if (sats.isEmpty()) sats = DishMath.defaults();
    }

    TextView tv(String s, int sz, int col, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s); v.setTextSize(sz); v.setTextColor(col);
        v.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
        v.setGravity(Gravity.RIGHT); v.setTextDirection(View.TEXT_DIRECTION_RTL);
        return v;
    }

    TextView pill(String s) {
        TextView v = tv(s, 15, 0xFFFFFFFF, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.PUR); g.setCornerRadius(dp(14));
        v.setBackground(g);
        return v;
    }

    void build() {
        ScrollView sv = new ScrollView(this);
        Theme.applyBackground(sv);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(24), dp(16), dp(24));
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.addView(tv(t("title", "ضبط الطبق"), 24, Theme.TXT, true));
        TextView warn = tv(t("disclaimer", "مساعد تقريبي فقط: لا يقيس قوة الإشارة، والبوصلة بتتلخبط جنب المعدن (الطبق، الحديد، الموبايل المغناطيسي). اضبط الطبق نهائياً على قوة الإشارة في الريسيفر."), 13, Theme.WARN_TXT, false);
        warn.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable wg = new GradientDrawable(); wg.setColor(Theme.WARN_BG); wg.setCornerRadius(dp(12));
        warn.setBackground(wg);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2); wl.topMargin = dp(10); wl.bottomMargin = dp(10);
        l.addView(warn, wl);

        tvSat = tv("", 17, Theme.TXT, true);
        l.addView(tvSat);
        TextView pick = pill(t("pick_sat", "اختر القمر"));
        pick.setOnClickListener(v -> pickSat());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2); pl.topMargin = dp(6); pl.bottomMargin = dp(10);
        l.addView(pick, pl);

        tvLoc = tv("", 15, Theme.TXT, false);
        l.addView(tvLoc);
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView gps = pill(t("use_gps", "مكاني (GPS)"));
        gps.setOnClickListener(v -> getGps());
        TextView man = pill(t("manual", "اكتب الإحداثيات"));
        man.setOnClickListener(v -> manual());
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, -2, 1); a1.setMargins(dp(4), dp(6), dp(4), dp(10));
        row.addView(gps, a1); row.addView(man, a1);
        l.addView(row);

        tvInfo = tv("", 16, Theme.TXT, false);
        tvInfo.setPadding(dp(10), dp(10), dp(10), dp(10));
        l.addView(tvInfo);

        arrow = new Arrow(this);
        l.addView(arrow, new LinearLayout.LayoutParams(-1, dp(190)));
        tvGuide = tv(t("wait_sensor", "حرّك الموبايل ببطء..."), 20, Theme.TXT, true);
        tvGuide.setGravity(Gravity.CENTER);
        l.addView(tvGuide);
        TextView how = tv(t("howto", "امسك الموبايل وضهره ناحية القمر (زي ما بتوجّه الطبق)، ومتحركوش بسرعة."), 13, Theme.MUT, false);
        how.setPadding(0, dp(8), 0, dp(8));
        l.addView(how);

        stepBtn = pill(t("step_lnb", "الخطوة الجاية: ضبط الـ LNB"));
        stepBtn.setOnClickListener(v -> { lnbMode = !lnbMode; lastHint = ""; setStepTexts(); });
        l.addView(stepBtn, pl);
        tvStep = tv("", 13, Theme.MUT, false);
        tvStep.setPadding(0, 0, 0, dp(8));
        l.addView(tvStep);
        setStepTexts();
        TextView camBtn = pill(t("camera", "وضع الكاميرا"));
        camBtn.setOnClickListener(v -> toggleCamera());
        l.addView(camBtn, pl);
        camBox = new FrameLayout(this);
        l.addView(camBox, new LinearLayout.LayoutParams(-1, 0));
        TextView spk = pill(t("voice", "النطق: شغال"));
        spk.setOnClickListener(v -> { speak = !speak; spk.setText(speak ? t("voice", "النطق: شغال") : t("voice_off", "النطق: واقف")); });
        l.addView(spk, pl);
        sv.addView(l);
        setContentView(sv);
    }

    void setStepTexts() {
        if (lnbMode) {
            stepBtn.setText(t("step_back", "رجوع لضبط الاتجاه والميل"));
            tvStep.setText(t("lnb_howto", "الخطوة 2 (الـ LNB): ثبّت الموبايل على دراع الـ LNB وضهره ناحية القمر وحافته الطويلة ماشية مع الدراع، وبعدين لف الـ LNB لحد ما الرقم يتساوى. الاتجاه والميل لازم يكونوا مضبوطين الأول."));
            tvGuide.setText(t("wait_sensor", "حرّك الموبايل ببطء..."));
        } else {
            stepBtn.setText(t("step_lnb", "الخطوة الجاية: ضبط الـ LNB"));
            tvStep.setText(t("az_howto", "الخطوة 1: اضبط الاتجاه والميل. بعدها اضغط الزر اللي فوق لضبط الـ LNB."));
        }
    }

    void say(String key, String text, int n) {
        long now = System.currentTimeMillis();
        if (!speak || now - lastSpeak < 4000 || text.equals(lastHint)) return;
        lastSpeak = now; lastHint = text;
        // Recorded clips (voice/<key>.ogg and voice/n<N>.ogg in the app files folder) when present, else Text-to-Speech.
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "voice");
            java.io.File c1 = new java.io.File(dir, key + ".ogg");
            java.io.File c2 = n >= 0 ? new java.io.File(dir, "n" + n + ".ogg") : null;
            if (c1.exists() && (c2 == null || c2.exists())) {
                final java.io.File second = c2;
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(c1.getPath());
                mp.setOnCompletionListener(m -> {
                    m.release();
                    if (second != null) try {
                        MediaPlayer m2 = new MediaPlayer();
                        m2.setDataSource(second.getPath());
                        m2.setOnCompletionListener(MediaPlayer::release);
                        m2.prepare(); m2.start();
                    } catch (Exception e) { }
                });
                mp.prepare(); mp.start();
                return;
            }
        } catch (Exception e) { }
        if (ttsOk) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null);
    }

    void pickSat() {
        String[] n = new String[sats.size()];
        for (int i = 0; i < n.length; i++) n[i] = sats.get(i).name;
        new android.app.AlertDialog.Builder(this).setTitle(t("pick_sat", "اختر القمر")).setItems(n, (d, w) -> {
            satIdx = w; sp.edit().putInt("dish_sat", w).apply(); refresh();
        }).show();
    }

    void manual() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        final EditText a = new EditText(this), o = new EditText(this);
        a.setHint(t("lat_hint", "خط العرض (مثال 30.04)")); o.setHint(t("lon_hint", "خط الطول (مثال 31.23)"));
        int it = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;
        a.setInputType(it); o.setInputType(it);
        box.addView(a); box.addView(o);
        new android.app.AlertDialog.Builder(this).setView(box).setPositiveButton("OK", (d, w) -> {
            try {
                double la = Double.parseDouble(a.getText().toString().trim());
                double lo = Double.parseDouble(o.getText().toString().trim());
                if (la < -80 || la > 80 || lo < -180 || lo > 180) { Toast.makeText(this, t("bad_loc", "إحداثيات غير صحيحة"), Toast.LENGTH_SHORT).show(); return; }
                setLoc(la, lo);
            } catch (Exception e) { Toast.makeText(this, t("bad_loc", "إحداثيات غير صحيحة"), Toast.LENGTH_SHORT).show(); }
        }).setNegativeButton(t("cancel", "إلغاء"), null).show();
    }

    void setLoc(double la, double lo) {
        lat = la; lon = lo;
        sp.edit().putFloat("dish_lat", (float) la).putFloat("dish_lon", (float) lo).apply();
        updateDecl();
        refresh();
    }

    void updateDecl() {
        if (lat == null) return;
        try { decl = new GeomagneticField(lat.floatValue(), lon.floatValue(), 0, System.currentTimeMillis()).getDeclination(); } catch (Exception e) { decl = 0; }
    }

    void getGps() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
            return;
        }
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String p : lm.getProviders(true)) {
                Location x = lm.getLastKnownLocation(p);
                if (x != null && (best == null || x.getTime() > best.getTime())) best = x;
            }
            if (best != null) setLoc(best.getLatitude(), best.getLongitude());
            else Toast.makeText(this, t("gps_wait", "بدوّر على موقعك..."), Toast.LENGTH_SHORT).show();
            String prov = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                    : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
            if (prov == null) { if (best == null) Toast.makeText(this, t("gps_off", "شغّل الموقع من إعدادات الموبايل"), Toast.LENGTH_LONG).show(); return; }
            lm.requestSingleUpdate(prov, new LocationListener() {
                public void onLocationChanged(Location x) { setLoc(x.getLatitude(), x.getLongitude()); }
                public void onStatusChanged(String p, int s, android.os.Bundle e) {}
                public void onProviderEnabled(String p) {}
                public void onProviderDisabled(String p) {}
            }, getMainLooper());
        } catch (Exception e) {
            Toast.makeText(this, t("gps_fail", "مقدرتش أجيب الموقع، اكتب الإحداثيات"), Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        boolean ok = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if (rc == 1 && ok) getGps();
        if (rc == 2 && ok) toggleCamera();
    }

    void toggleCamera() {
        if (cam != null) {
            camBox.removeAllViews(); cam = null;
            camBox.setLayoutParams(new LinearLayout.LayoutParams(-1, 0));
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 2);
            return;
        }
        cam = new CamView(this);
        camBox.addView(cam, new FrameLayout.LayoutParams(-1, -1));
        camBox.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(320)));
    }

    void refresh() {
        DishMath.Sat s = sats.get(satIdx);
        tvSat.setText(t("sat", "القمر: ") + s.name);
        if (lat == null) {
            tvLoc.setText(t("no_loc", "المكان لسه متحددش"));
            tvInfo.setText(""); look = null; return;
        }
        updateDecl();
        tvLoc.setText(String.format(Locale.US, "%s %.4f , %.4f", t("loc", "مكانك:"), lat, lon));
        look = DishMath.look(lat, lon, s.lon);
        if (!look.visible()) {
            tvInfo.setText(t("below", "القمر ده تحت الأفق من مكانك، مش هينفع."));
            look = null; return;
        }
        tvInfo.setText(String.format(Locale.US, "%s %.1f°\n%s %.1f°\n%s %.1f°",
                t("az", "الاتجاه (من الشمال الحقيقي):"), look.az,
                t("el", "زاوية الميل:"), look.el,
                t("skew", "ميل الـ LNB (تقريبي):"), look.skew));
    }

    @Override protected void onResume() {
        super.onResume();
        Sensor r = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (r != null) sm.registerListener(this, r, SensorManager.SENSOR_DELAY_UI);
        else tvGuide.setText(t("no_sensor", "الموبايل ده مفيهوش حساس اتجاه"));
    }

    @Override protected void onPause() { super.onPause(); sm.unregisterListener(this); }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (tts != null) { tts.stop(); tts.shutdown(); }
    }

    public void onAccuracyChanged(Sensor s, int a) {}

    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rot, e.values);
        // Back of the phone points along -Z of the device. World: x=east, y=north, z=up.
        double E = -rot[2], N = -rot[5], U = -rot[8];
        phoneAz = DishMath.norm360(Math.toDegrees(Math.atan2(E, N)) + decl);
        phoneEl = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, U))));
        // LNB arm angle: tilt of the phone's short (X) axis about the pointing axis, from the horizontal sideways direction.
        double px = E, py = N, pz = U;
        double hx = -py, hy = px, hz = 0; // up x p, horizontal and sideways
        double hn = Math.sqrt(hx * hx + hy * hy);
        if (hn > 0.2) {
            hx /= hn; hy /= hn;
            double vx = py * hz - pz * hy, vy = pz * hx - px * hz, vz = px * hy - py * hx; // p x h
            double ax = rot[0], ay = rot[3], az = rot[6]; // phone X axis in world
            double t = Math.toDegrees(Math.atan2(ax * vx + ay * vy + az * vz, ax * hx + ay * hy + az * hz));
            if (t > 90) t -= 180; else if (t < -90) t += 180;
            lnbTilt = RemoteConfig.b("dish.skew_flip", false) ? -t : t;
        } else lnbTilt = Double.NaN;
        haveRot = true;
        if (cam != null) cam.invalidate();
        guide();
    }

    double wrap(double a) { return DishMath.norm180(a); }

    void guide() {
        if (look == null) { arrow.set(Double.NaN, Double.NaN); return; }
        if (lnbMode) {
            if (Double.isNaN(lnbTilt)) { tvGuide.setText(t("lnb_axis", "وجّه ضهر الموبايل ناحية القمر")); arrow.set(Double.NaN, Double.NaN); return; }
            double ds = wrap(look.skew - lnbTilt);
            arrow.set(ds * 1.0, 0);
            String m2;
            if (Math.abs(ds) <= 2) { m2 = t("lnb_ok", "الـ LNB تمام"); say("lnb_ok", m2, -1); }
            else {
                int n2 = (int) Math.round(Math.abs(ds));
                boolean r = ds > 0;
                m2 = (r ? t("lnb_right", "لف الـ LNB يمين") : t("lnb_left", "لف الـ LNB شمال")) + " " + n2;
                say(r ? "lnb_right" : "lnb_left", m2, n2);
            }
            tvGuide.setText(m2 + String.format(Locale.US, "\n(%.0f° / %.0f°)", lnbTilt, look.skew));
            return;
        }
        double da = wrap(look.az - phoneAz), de = look.el - phoneEl;
        arrow.set(da, de);
        String msg;
        if (Math.abs(da) <= 2 && Math.abs(de) <= 2) msg = t("ok", "تمام، ده الاتجاه");
        else if (Math.abs(da) > 2 && Math.abs(da) >= Math.abs(de))
            msg = String.format(Locale.US, "%s %d", da > 0 ? t("right", "لف يمين") : t("left", "لف شمال"), Math.round(Math.abs(da)));
        else msg = String.format(Locale.US, "%s %d", de > 0 ? t("up", "ارفع لفوق") : t("down", "نزّل لتحت"), Math.round(Math.abs(de)));
        tvGuide.setText(msg);
        String key = msg.equals(t("ok", "تمام، ده الاتجاه")) ? "ok"
                : Math.abs(da) > 2 && Math.abs(da) >= Math.abs(de) ? (da > 0 ? "right" : "left") : (de > 0 ? "up" : "down");
        int nn = key.equals("ok") ? -1 : (int) Math.round(Math.abs(key.equals("right") || key.equals("left") ? da : de));
        say(key, msg, nn);
    }

    class Arrow extends View {
        double da = Double.NaN, de = Double.NaN;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Arrow(Context c) { super(c); }
        void set(double a, double e) { da = a; de = e; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(3)); p.setColor(Theme.LINE);
            c.drawCircle(cx, cy, dp(70), p);
            if (Double.isNaN(da)) return;
            boolean ok = Math.abs(da) <= 2 && Math.abs(de) <= 2;
            p.setColor(ok ? Theme.GRN : Theme.PUR_L); p.setStyle(Paint.Style.FILL);
            if (ok) { c.drawCircle(cx, cy, dp(18), p); return; }
            // dot shows where the satellite is relative to where the phone points (10 degrees = 12 dp)
            double x = Math.max(-dp(70), Math.min(dp(70), da * dp(70) / 30.0));
            double y = Math.max(-dp(70), Math.min(dp(70), -de * dp(70) / 30.0));
            p.setStrokeWidth(dp(4)); p.setStyle(Paint.Style.STROKE); p.setColor(Theme.MUT);
            c.drawLine(cx, cy, (float) (cx + x), (float) (cy + y), p);
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.PUR_L);
            c.drawCircle((float) (cx + x), (float) (cy + y), dp(12), p);
            p.setColor(Theme.TXT); c.drawCircle(cx, cy, dp(4), p);
        }
    }

    class CamView extends FrameLayout implements SurfaceHolder.Callback {
        Camera camera;
        SurfaceView sv;
        float hFov = 60, vFov = 45;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        CamView(Context c) {
            super(c);
            sv = new SurfaceView(c);
            addView(sv, new FrameLayout.LayoutParams(-1, -1));
            sv.getHolder().addCallback(this);
            setWillNotDraw(false);
        }
        public void surfaceCreated(SurfaceHolder h) {
            try {
                camera = Camera.open();
                Camera.Parameters pr = camera.getParameters();
                hFov = pr.getHorizontalViewAngle(); vFov = pr.getVerticalViewAngle();
                camera.setDisplayOrientation(90);
                camera.setPreviewDisplay(h);
                camera.startPreview();
            } catch (Exception e) {
                Toast.makeText(getContext(), t("cam_fail", "الكاميرا مفتحتش"), Toast.LENGTH_SHORT).show();
            }
        }
        public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {}
        public void surfaceDestroyed(SurfaceHolder h) {
            if (camera != null) { try { camera.stopPreview(); camera.release(); } catch (Exception e) {} camera = null; }
        }
        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            int w = getWidth(), h = getHeight();
            p.setColor(0xFFFFFFFF); p.setStrokeWidth(dp(2)); p.setStyle(Paint.Style.STROKE);
            c.drawLine(w / 2 - dp(14), h / 2, w / 2 + dp(14), h / 2, p);
            c.drawLine(w / 2, h / 2 - dp(14), w / 2, h / 2 + dp(14), p);
            if (look == null || !haveRot) return;
            // portrait: screen x spans the sensor's vertical angle, screen y the horizontal one
            double da = wrap(look.az - phoneAz), de = look.el - phoneEl;
            double fx = Math.max(10, vFov), fy = Math.max(10, hFov);
            double x = w / 2 + da / fx * w, y = h / 2 - de / fy * h;
            boolean in = x > 0 && x < w && y > 0 && y < h;
            p.setStyle(Paint.Style.FILL); p.setColor(in ? 0xFF2EC27E : 0xFFE5A50A);
            if (in) c.drawCircle((float) x, (float) y, dp(16), p);
            else {
                float ex = (float) Math.max(dp(16), Math.min(w - dp(16), x)), ey = (float) Math.max(dp(16), Math.min(h - dp(16), y));
                c.drawCircle(ex, ey, dp(10), p);
            }
        }
    }
}
