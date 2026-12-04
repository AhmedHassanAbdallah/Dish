# محرر القنوات | Channel Editor

تطبيق أندرويد لتعديل ملفات قنوات الريسيفرات والشاشات: صن بلص (db15)، توين، CHMax، GX، HiSilicon (xml و db)، LG TLL، Samsung ZIP،
مع دمج الملفات، والمحول بين الصيغ، وضبط الطبق، وملفات قنوات جاهزة بتتحدث من الريبو ده.

## محتويات الريبو

| المسار | المحتوى |
|---|---|
| `src/com/ezaza/sunedit/` | كود التطبيق (Java، بدون Gradle) |
| `res/` | أيقونات التطبيق (بتتعمل بـ `tools/make_icons.py`) |
| `assets/` | الملفات الجاهزة جوه التطبيق، و`config.json` الافتراضي، وملفات الشاشات `smarttv/` |
| `channel-files/` | الملفات اللي التطبيق بينزّلها من GitHub (`manifest.json`، `config.json`، `starters.json`) |
| `tools/` | أدوات: توليد أكواد التفعيل، الأيقونات، فهرس ملفات الشاشات |
| `build.sh` | بناء APK موقّع |

> التطبيق بيقرا `channel-files/` من فرع **main**، فأي تعديل هناك بيوصل للمستخدمين بعد الدمج في main.

## البناء

محتاج Android SDK فيه `platforms;android-36` و`build-tools;36.1.0`، وJDK 17 أو أحدث.

```bash
export ANDROID_HOME=$HOME/sdk
KEYSTORE=$HOME/release-key.jks KEYSTORE_PASSWORD='...' ./build.sh      # رقم النسخة من ملف VERSION
# الناتج: build/SunplusEditor-v<VERSION>.apk
```

رقم النسخة في `VERSION` لازم يساوي `android:versionCode` في `AndroidManifest.xml`.
مفتاح التوقيع (`release-key.jks`) وكلمة السر **مش** في الريبو؛ احتفظ بيهم، لأن أي تحديث لازم يتوقّع بنفس المفتاح.

## التفعيل والتحكم عن بعد (manifest.json)

- `licensing_enabled`: لو `false` التطبيق مفتوح للكل.
- `trial_days`: أيام التجربة من أول تشغيل على الجهاز.
- `banned_devices` / `banned_phones` / `exempt_phones` / `revoked_devices` / `revoke_all_at`.
- `stopped: true` + `stop_message`: إيقاف التطبيق مؤقتاً.
- `register_url` (اختياري): لو موجود، التطبيق بيطلب الاسم والموبايل ويسجل الجهاز مرة واحدة على الرابط ده (POST JSON).

### عمل كود تفعيل

الكود مربوط برقم الجهاز اللي بيظهر في أسفل الشاشة الرئيسية، ومتوقّع بالمفتاح الخاص `license-private.der`
(**ممنوع** يترفع على الريبو أو يتبعت لحد).

```bash
java tools/LicenseGen.java license-private.der K3ZA-BZPW L      # مدى الحياة
java tools/LicenseGen.java license-private.der K3ZA-BZPW Y      # سنة
java tools/LicenseGen.java license-private.der K3ZA-BZPW M      # شهر
java tools/LicenseGen.java license-private.der K3ZA-BZPW D 45   # 45 يوم
```

## إعدادات بدون نسخة جديدة (config.json)

النصوص على الشاشة الرئيسية، وترتيب الكروت، وسطور «ما الجديد»، وقاموس التعريب (`arabize.words`) بتتقرا من
`channel-files/config.json`. أي قيمة غلط بترجع للافتراضي المدمج.
