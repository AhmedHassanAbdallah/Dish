<div align="center">

# Channel Editor — محرر القنوات

**محرر ملفات قنوات الريسيفرات والشاشات على أندرويد. واجهة عربية بسيطة، وكل حفظ بيطلع ملف جديد والأصلي ما بيتغيرش.**

*An Android app with an Arabic interface to edit receiver and TV channel files. Every save creates a new file; the original is never changed.*

![release](https://img.shields.io/github/v/release/AhmedHassanAbdallah/Dish?style=for-the-badge&labelColor=4C1D95&color=7C3AED)
![downloads](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/AhmedHassanAbdallah/Dish/main/docs/downloads.json&style=for-the-badge&labelColor=4C1D95&color=7C3AED)
![platform Android](https://img.shields.io/badge/platform-Android-7C3AED?style=for-the-badge&labelColor=4C1D95&color=7C3AED&logo=android&logoColor=white)
![min Android 6.0+](https://img.shields.io/badge/min%20Android-6.0%2B-6D28D9?style=for-the-badge&labelColor=4C1D95&color=6D28D9)
![ready files 98 + 39](https://img.shields.io/badge/ready%20files-98%20%2B%2039-8B5CF6?style=for-the-badge&labelColor=4C1D95&color=8B5CF6)
![license All Rights Reserved](https://img.shields.io/badge/license-All%20Rights%20Reserved-6D28D9?style=for-the-badge&labelColor=4C1D95&color=6D28D9)

[📥 التحميل](#-التركيب-من-ملف-apk--install) · [🔄 التحديث](#-التحديث-بدون-نسخة-جديدة--updates-without-a-new-release) · [✨ المزايا](#-المزايا-الكاملة-بالعربية) · [🇬🇧 English](#-full-features-in-english) · [💻 Windows](#-نسخة-ويندوز-beta--windows-version-beta) · [🧩 Build](#-البناء-من-المصدر--build-from-source)

</div>

> ## ⚠️ Legal notice
>
> Copyright (c) 2026 Ahmed Hassan. **All rights reserved.** This repository is public for viewing, and for downloading and installing the released app for personal use only. **No use, copying, modification or redistribution of any part of this repository (source code, channel files, images, texts or the app) is allowed without the owner's personal permission.** Permission is given only in writing by the owner. Any copy used without that permission is unauthorized use, and anyone who does so may be held legally liable. See [LICENSE](LICENSE).
>
> ⚠️ **إشعار قانوني:** جميع الحقوق محفوظة لـ Ahmed Hassan. ممنوع الاستخدام أو النسخ أو التعديل أو إعادة النشر لأي جزء من الريبو إلا بإذن شخصي من المالك، والإذن بيكون كتابي من المالك. أي نسخة من غير إذن كتابي تعتبر استخدام غير مصرّح، وصاحبها يتعرض للمساءلة القانونية.

## 🔧 نصوص بتتغير من السيرفر من غير نسخة جديدة

التطبيق بيقرأ `channel-files/config.json` عند الفتح (وبيحتفظ بآخر نسخة سليمة لو النت قطع). اللي بيتغير من هناك:
- `update.lines` / `update.title` / `update.cta` / `update.force_update`: نص نافذة «ما الجديد».
- `notify.title` / `notify.head`: نص الإشعار.
- `home.order` / `home.hidden`: ترتيب كروت الشاشة الرئيسية وإخفاؤها.
- `home.texts`: نصوص الشاشة الرئيسية — `header`، `buttons`، `smart`، `merge`، `convert`، و`chipsets.<id>` لكل نوع (صن بلص، توين، CHMax، GX، HiSilicon xml، HiSilicon db، LG، Samsung، سوفتوير).
  - كل كارت فيه `title` و`sub` و`desc` و`icon`، وأي قيمة ناقصة بترجع للنص الأصلي.
  - الأطوال محدودة (عنوان 40 حرف، وصف 60، لابل الأيقونة 10) عشان التصميم ما يبوظش.
- `arabize.words`: قاموس التعريب.

## 🎯 إيه هو البرنامج؟

محرر قنوات بيفتح ملفات القنوات بتاعة الريسيفرات والشاشات، ويخليك تعدّل أسماء القنوات وترتيبها وتحذف وتخفي وتعرّب، وبعدها تحفظ نسخة جديدة تحمّلها على الجهاز. كل ده من الموبايل، من غير كمبيوتر.

## 🗂️ الصيغ المدعومة

| الصيغة | الامتداد | التعديل |
|---|---|---|
| Sunplus (db15) | `.bin` | تحرير كامل: قنوات، أقمار، ترددات، تعريب، ترتيب |
| CHMax | `.chl` | بحث، تعديل أسماء، حذف، ترتيب، مفضلة |
| Twin | `.db` | بحث، تعديل اسم، حذف |
| HiSilicon | `.xml` / `.db` | تحويل وتعديل |
| LG Smart TV | `.TLL` | أسماء، ترتيب، إخفاء، حذف |
| Samsung Smart TV | `Channel_list_T-*.zip` | أسماء، ترتيب، إخفاء، حذف |
| ميديا تيك (تلفزيون) | `channel.db` | أسماء، حذف، تغيير رقم القناة |
| توشيبا (تلفزيون) | `servicelist.db` | أسماء، ترتيب، حذف |
| GX (محدود) | `.sdx` | تغيير الاسم بنفس الطول فقط |

وفيه **دمج ملفات القنوات** (Sunplus / CHMax / HiSilicon xml) و**تحويل صيغة** بين Sunplus وCHMax وHiSilicon (وGX أسماء فقط)، واستيراد الترددات ومطابقة ملفات القنوات.

## ✨ أهم المزايا

- 🔤 **تعريب** تلقائي للأسماء من قاموس مدمج، والتطويل العربي وتوحيد أطوال الأسماء.
- 🧠 البرنامج **بيتعلم من تعديلاتك** وبيعرّب نفس الاسم لوحده بعد كده.
- 🧹 تنظيف ملفات القنوات: الحروف الغريبة والأسماء الفاضية وقنوات الاختبار.
- 🗃️ **98 ملف جاهز** للريسيفرات و**39 ملف** لشاشات LG وSamsung جوه التطبيق، عربي وإنجليزي، مسلم ومسيحي.
- 🔒 الملف الأصلي **ما بيتغيرش**، والحفظ دايماً في ملف جديد. ومكتبة خاصة جوه التطبيق لحفظ نسخك.
- 🌗 وضع فاتح وداكن. التطبيق **ما بيرفعش** ملفات القنوات على أي سيرفر.

## 📥 التركيب من ملف APK / Install

1. افتح صفحة الإصدارات: **[Releases (آخر إصدار)](https://github.com/AhmedHassanAbdallah/Dish/releases/latest)**.
2. نزّل ملف `SunplusEditor-v<رقم>.apk` من قسم Assets (أو `SunplusEditor.apk` لنفس الملف باسم ثابت).
3. افتح الملف من الموبايل. لو أندرويد سأل، اسمح بالتثبيت من المتصفح أو مدير الملفات (Install unknown apps).
4. اضغط تثبيت، وافتح البرنامج.
5. عشان الحفظ يبقى تلقائي في مجلد `SunplusEditor`، فعّل «السماح بإدارة كل الملفات» لما البرنامج يطلبه. وتقدر تختار مكان الحفظ يدوي لو تحب.

الحد الأدنى Android 6.0.

*Requires Android 6.0 or newer. Download the APK from the latest release, allow installs from your browser or file manager, then install.*

## 🔄 التحديث بدون نسخة جديدة / Updates without a new release

- زر «تحديث ملفات القنوات» جوه التطبيق بينزّل الملفات الجاهزة الجديدة من مجلد [`channel-files`](channel-files) مباشرة. ملف `manifest.json` فيه حجم وبصمة SHA-256 لكل ملف، والتطبيق ما بينزّلش غير الملف اللي اتغيّر ويتأكد من بصمته.
- ملف [`channel-files/config.json`](channel-files/config.json) بيتحكم في حاجات من السيرفر: قاموس التعريب، ونص شاشة «ما الجديد»، وإشعار التحديث، وترتيب الشاشة الرئيسية. أي تعديل فيه بيوصل للمستخدمين **من غير نسخة جديدة**.
- لما تنزل نسخة APK جديدة بيظهر للمستخدم شاشة التحديث بنص الإصدار.

*Ready channel files, the Arabization dictionary and the in-app "what's new" text are served from `channel-files/` (`manifest.json`, `config.json`), so most changes reach users without a new APK.*

## 🕘 سجل الإصدارات / Changelog (v87 → v97)

مأخوذ من نصوص الإصدارات في صفحة [Releases](https://github.com/AhmedHassanAbdallah/Dish/releases).

### v97
- ✨ التعريب بقى أقوى: قاموس قنوات وكلمات، والحروف المركبة، وحرف Q بقى ق.
- 🧠 بيتعلم منك: أي اسم تعدّله بإيدك بيتحفظ ويتعرّب لوحده بعد كده.
- 🔢 أرقام الفرانكو (3، 7، 5، 2) بتتحول صح جوه الأسماء.
- 🧩 تنظيف ملفات القنوات: التطويل والحروف الغريبة والأسماء الفاضية.
- ⚙️ نص التحديث من السيرفر، وأي تعديل بيوصل من غير نسخة جديدة.

### v91 و v92
- 🌐 تعريب تلقائي أدق: الفتح، الرحمة، الرسالة، الشارقة، الأزهري.
- 📄 التعريب شغال على كل الصيغ: صن بلص db15، CHMax chl، HiSilicon xml، HiSilicon db، GX، LG TLL.
- 🗂️ زر تعريب جديد في HiSilicon db.
- ✏️ التطويل مقفول افتراضياً، والاسم بيتحفظ من غير تطويل.
- 🐞 إصلاح: أول حرف من الاسم العربي في ملفات GX كان بيضيع.
- ⚙️ إعدادات البرنامج من السيرفر.

### v88 و v89 و v90
- 🔀 **دمج ملفات القنوات**: زر يجمع كذا ملف في ملف واحد بدون تكرار (صن بلص db15 / CHMax chl / HiSilicon xml).
- ✏️ فتح الملف المدمج في المحرر وتعديله من شاشة النتيجة.
- 🏠 ترتيب جديد للشاشة الرئيسية، وسهمين لأول القائمة وآخرها في القوائم الطويلة.
- 🗂️ تايل HiSilicon db جديد (NSVC)، للتحرير فقط.
- 💾 علامة واضحة على دامبات الفلاش: نسخة فلاش كاملة وليست ملف قنوات.
- 📺 ملفات وأيقونات ريسيفرات جديدة (T20/T32 وT38 وغيرهم)، والمكتبة بقت 551 ريسيفر.
- 🌐 تعريب تلقائي أدق وبيشمل قنوات أكتر، ودايلوج «تم التحديث» بيعرض الجديد.

### v87
- تحسينات عامة.

## 📥 التحميل / Download

https://github.com/AhmedHassanAbdallah/Dish/releases/latest

### 💻 نسخة ويندوز (Beta) / Windows version (Beta)

نسخة ويندوز 64-bit بواجهة عربية، تدعم ملفات Sunplus وCHMax وLG (.TLL) وSamsung، والحفظ دائماً كملف جديد.

Windows 64-bit app with an Arabic interface. Supports Sunplus, CHMax, LG (.TLL) and Samsung files, and always saves to a new file.

- 📥 تحميل مباشر / Direct download: https://github.com/AhmedHassanAbdallah/Dish/releases/download/windows-v3-beta/ChannelEditor-windows-beta.exe
- 📝 ملاحظات النسخة / Release notes: https://github.com/AhmedHassanAbdallah/Dish/releases/tag/windows-v3-beta

## ✨ المزايا الكاملة بالعربية

### الأدوات الصغيرة والعامة

- بحث بالاسم داخل القنوات وداخل الملفات الجاهزة.
- تعديل الأسماء، الترتيب، الإخفاء، والحذف حسب الصيغة المدعومة.
- تعريب أسماء القنوات وحذف قنوات الاختبار أو المحتوى غير المناسب عند توفر ذلك للصيغة.
- فتح ملف من الجهاز أو من المكتبة الجاهزة داخل التطبيق.
- مكتبة خاصة داخل التطبيق لحفظ نسخ المستخدم، إعادة تسميتها، فتحها، تصديرها، أو حذفها.
- الحفظ دائماً كملف جديد؛ الملف الأصلي لا يتغير أبداً.
- واجهة عربية، مع ملفات جاهزة عربية وإنجليزية.
- وضع فاتح وداكن.
- رجوع آمن إلى الشاشة الرئيسية، ودعم سحبة الرجوع الحديثة في Android.
- زر «إرسال تقرير للمطور» في أسفل التطبيق: نموذج عربي للاسم ورقم الهاتف والرسالة ومرفقات الصورة أو الصوت أو الفيديو، مع إضافة إصدار Android وموديل الجهاز تلقائياً. الإرسال بالبريد أو واتساب أو SMS بدون خادم. حدود القنوات: البريد يدعم المرفقات، واتساب قد يحتاج اختيار جهة الاتصال يدوياً عند إرسال المرفقات، وSMS للنص فقط.

### تعديل GX المحدود

GX

- دعم محدود للنسخ المفحوصة GXDatabaseV66.05.sdx بنسختي wide وcompact، وGXDatabaseV1.00.sdx legacy.
- عرض وبحث وتغيير الاسم بنفس طوله فقط.
- لا نخمن الصيغ غير المدعومة؛ الصيغ المذكورة هنا هي التي تم التحقق منها.

### ملفات CHMax

CHMax

- ملفات JSON المرتبة لأجهزة Ali 2661/2662 وSalik Qmax وأجهزة GX التي تقبل CHMax.
- بحث، تعديل الأسماء، حذف، ترتيب، مفضلة، والحفظ كملف جديد.
- بطاقة مستقلة في الشاشة الرئيسية.

### ملفات Twin

Twin

- قواعد SQLite الخاصة بأجهزة توين بامتداد .db.
- بحث، تعديل الاسم، حذف، والحفظ كملف جديد.
- بطاقة مستقلة في الشاشة الرئيسية.

### قواعد بيانات التلفزيونات (ميديا تيك وتوشيبا)

MediaTek / Toshiba

- ملف `channel.db` بتاع شاشات ميديا تيك (جداول svl_3 وtsl_3 وsatl_3)، وملف `servicelist.db` بتاع توشيبا بنوعيه (ServiceItem وFavoriteItem).
- بحث، تعديل الاسم، حذف، وتغيير رقم القناة في ميديا تيك، والنقل في توشيبا.
- الحفظ في ملف جديد، والملف الأصلي ما بيتغيرش، وقبول التلفزيون للملف المعدّل لم يُجرَّب بعد.

### شاشات LG الداخلية

LG Smart TV

- ملفات TLL وGlobalClone00001.TLL.
- فتح، بحث، تعديل الاسم، الترتيب، الإخفاء، الحذف، وحفظ ملف جديد مع الحفاظ على الحقول غير المعروفة.
- 16 ملفاً جاهزاً داخل التطبيق، مسلم ومسيحي، لهذه الموديلات:
- 32LG520U-TA (الملف الداخلي 32LM550BPVA)
- LG LM 6370 PVA (الملف الداخلي 43LM6300PVB)
- LG NANO 4K UHD NU850B6L (الملف الداخلي 55NU850B6LA.DFUDLWE)
- LG UA84006LB (الملف الداخلي 65UA84006LB.DFUFLWE)
- LG UP 7500PVG (الملف الداخلي 50UP7500PVG)
- LG UQ91006LC (الملف الداخلي 55UQ91006LC)
- LGLH510 (الملف الداخلي 43LH510V-TD)
- LGUN7340PVC (الملف الداخلي 55UN7340PVC)

### شاشات Samsung الداخلية

Samsung Smart TV

- ملفات Channel_list_T-*.zip التي تحتوي قاعدة SQLite باسم dvbs.
- بحث، تعديل الاسم، الترتيب، الإخفاء، الحذف، وإعادة تجميع zip مع بقاء باقي الملفات داخل الحزمة كما هي.
- أسماء القنوات الفارغة تعرض بوضوح كقناة بدون اسم بدل أن تسبب تعطيلاً.
- 23 ملفاً جاهزاً داخل التطبيق:
- Channel_list_T-KSU2ECUABC-0090-2230.0.zip
- Channel_list_T-KSU2ECUABC-2003.0.zip
- Channel_list_T-KSU2EDUABC-0090-2123.9.zip
- Channel_list_T-KSU2EDUABC-1203.0.zip
- Channel_list_T-KSU2EDUABC-1400.0.zip
- Channel_list_T-KSU2EFUABC-0090-1106.0.zip
- Channel_list_T-KSU2EFUABC-0090-1150.2.zip
- Channel_list_T-KSU2EFUABC-0090-1221.4.zip
- Channel_list_T-KSU2EFUABC-0090-1300.9.zip
- Channel_list_T-KSU2EUABC-2301.1.zip
- Channel_list_T-KTS2UABC-1411.2.zip
- Channel_list_T-KTS2UABC-2101.1.zip
- Channel_list_T-KTS2UABC-2550.8.zip
- Channel_list_T-KTS2UABC-2601.1.zip
- Channel_list_T-KTS2UABC-2730.6.zip
- Channel_list_T-KTS2UABC-2740.1.zip
- Channel_list_T-NKLCUABC-0090-2202.0.zip
- Channel_list_T-NKLUABC-2730.6.zip
- Channel_list_T-PTMLDUABC-0090-2111.0.zip
- Channel_list_T-RSSFDUABC-1397.1.zip
- Channel_list_T-RSSFDUABC-1481.1.zip
- Channel_list_T-X22UDCUABC-0090-2211.7.zip
- Channel_list_T-X22UDHUABC-0100-1213.2.zip

### ملفات Sunplus

Sunplus db15

- فتح وتحرير ملفات db15 بامتداد .bin، وحفظ نسخة جديدة دون تغيير الملف الأصلي.
- إدارة الأقمار والترددات، واستيراد الترددات ومطابقة ملفات القنوات.
- العائلات المدعومة: Vanilla HSP V1، Vanilla HSP V2، Vanilla HSP V3 (2517 EG / JD)، DK/OTP V1، DK/OTP Multistream V1/V2/V3، ملفات Multistream V4 الجاهزة، Combo 4M، Combo 8M، PUB/EVB Blue Menu V1/V2، PUB V2، DK V2، DAKI db15، NET_1TN_LED_128 + H6MINI، NET_1TN_LED_256، صن بلص معكوس القطبية.
- بطاقة مستقلة في الشاشة الرئيسية.

### مكتبة الملفات الجاهزة

- 98 ملفاً جاهزاً للريسيفرات، مجمعة حسب الجهاز أو العائلة.
- 39 ملف شاشات داخلية: 16 LG و23 Samsung.
- نسخ عربية وإنجليزية، ونسخ مسلم ومسيحي حيث توفر النوعان.
- تشمل: 90% عربي إصدار 702، NET_1TN_LED_128 + H6MINI، NET_1TN_LED_256، فانيلا COMBO_Vanilla_HSP07L، فانيلا عربي، فانيلا إنجليزي، Vanilla HSP V3 2517 EG/JD، كومبو 4M و8M، Multistream V1/V2/V3/V4، ستار نت سيجا، صن بلص داكي، توين، CHMax ALFA، أوميجا كلاسيك وباور ستار، رويال 999 وستارنت X5 والأشباه، صن بلص معكوس القطبية، PUB V2، DK V2، ستارنت X5، ونسخاً إسلامية ومسيحية إضافية.

### HiSilicon

- تحويل وتعديل ملفات channel_list.xml (وقواعد HiSilicon db) من داخل التطبيق.
- الملفات الجاهزة لـ HiSilicon وGX قريباً.

### قريباً

Device software

- بطاقة سوفتوير الأجهزة موجودة كقريباً.

## ✨ Full features in English

### Small and general editing tools

- Search by channel name and ready-file name.
- Rename, reorder, hide, and delete where the format supports it.
- Arabic-name conversion and removal of test or adult channels where supported.
- Open a file from device storage or from the bundled ready-file library.
- Private in-app library for saved user copies: save, rename, open, export, or delete.
- Every save creates a new file; the original file is never modified.
- Arabic interface with Arabic and English ready files.
- Light and dark modes.
- Safe back navigation to home, including modern Android predictive back.
- A bottom “Send report to developer” button with an Arabic form for name, phone, message, image/audio/video attachments, and automatic Android version and device model. Sending uses email, WhatsApp, or SMS with no backend. Channel limits: email supports attachments, WhatsApp may require choosing the contact manually when sending attachments, and SMS is text-only.

### Limited GX editing

GX

- Limited support for the verified GXDatabaseV66.05.sdx wide and compact variants and GXDatabaseV1.00.sdx legacy.
- Browse, search, and rename with the same byte length only.
- Unsupported formats are not guessed; only the listed verified variants are supported.

### CHMax files

CHMax

- Ordered JSON files for Ali 2661/2662, Salik Qmax, and GX receivers that accept CHMax.
- Search, rename, delete, reorder, favorites, and save-as-new.
- Separate home card.

### Twin files

Twin

- Twin SQLite channel databases with the .db extension.
- Search, rename, delete, and save-as-new.
- Separate home card.

### LG internal-receiver screens

LG Smart TV

- TLL and GlobalClone00001.TLL files.
- Open, search, rename, reorder, hide, delete, and save a new file while preserving unknown fields.
- 16 bundled ready files, Muslim and Christian, for these models:
- 32LG520U-TA (internal file model 32LM550BPVA)
- LG LM 6370 PVA (internal file model 43LM6300PVB)
- LG NANO 4K UHD NU850B6L (internal file model 55NU850B6LA.DFUDLWE)
- LG UA84006LB (internal file model 65UA84006LB.DFUFLWE)
- LG UP 7500PVG (internal file model 50UP7500PVG)
- LG UQ91006LC (internal file model 55UQ91006LC)
- LGLH510 (internal file model 43LH510V-TD)
- LGUN7340PVC (internal file model 55UN7340PVC)

### Samsung internal-receiver screens

Samsung Smart TV

- Channel_list_T-*.zip packages containing a SQLite dvbs database.
- Search, rename, reorder, hide, delete, and repack while preserving every other zip member.
- Blank channel names are shown clearly as an unnamed channel instead of causing a crash.
- 23 bundled ready files:
- Channel_list_T-KSU2ECUABC-0090-2230.0.zip
- Channel_list_T-KSU2ECUABC-2003.0.zip
- Channel_list_T-KSU2EDUABC-0090-2123.9.zip
- Channel_list_T-KSU2EDUABC-1203.0.zip
- Channel_list_T-KSU2EDUABC-1400.0.zip
- Channel_list_T-KSU2EFUABC-0090-1106.0.zip
- Channel_list_T-KSU2EFUABC-0090-1150.2.zip
- Channel_list_T-KSU2EFUABC-0090-1221.4.zip
- Channel_list_T-KSU2EFUABC-0090-1300.9.zip
- Channel_list_T-KSU2EUABC-2301.1.zip
- Channel_list_T-KTS2UABC-1411.2.zip
- Channel_list_T-KTS2UABC-2101.1.zip
- Channel_list_T-KTS2UABC-2550.8.zip
- Channel_list_T-KTS2UABC-2601.1.zip
- Channel_list_T-KTS2UABC-2730.6.zip
- Channel_list_T-KTS2UABC-2740.1.zip
- Channel_list_T-NKLCUABC-0090-2202.0.zip
- Channel_list_T-NKLUABC-2730.6.zip
- Channel_list_T-PTMLDUABC-0090-2111.0.zip
- Channel_list_T-RSSFDUABC-1397.1.zip
- Channel_list_T-RSSFDUABC-1481.1.zip
- Channel_list_T-X22UDCUABC-0090-2211.7.zip
- Channel_list_T-X22UDHUABC-0100-1213.2.zip

### Sunplus files

Sunplus db15

- Open and edit db15 channel files with the .bin extension, always saving a new copy and leaving the original unchanged.
- Satellite and transponder management, transponder import, and channel-file matching.
- Supported families: Vanilla HSP V1, Vanilla HSP V2, Vanilla HSP V3 (2517 EG / JD), DK/OTP V1, DK/OTP Multistream V1/V2/V3, ready Multistream V4 files, Combo 4M, Combo 8M, PUB/EVB Blue Menu V1/V2, PUB V2, DK V2, DAKI db15, NET_1TN_LED_128 + H6MINI, NET_1TN_LED_256, reversed-polarity Sunplus files, and additional HSP V1/V2 and DAKI variants.
- Separate home card.

### Ready-file library

- 98 ready receiver files grouped by device or family.
- 39 internal-screen files: 16 LG and 23 Samsung.
- Arabic and English editions, plus Muslim and Christian editions where both exist.
- Includes 90% Arabic version 702, NET_1TN_LED_128 + H6MINI, NET_1TN_LED_256, Vanilla COMBO_Vanilla_HSP07L, Arabic Vanilla, English Vanilla, Vanilla HSP V3 2517 EG/JD, Combo 4M/8M, Multistream V1/V2/V3/V4, StarNet Sega, Sunplus DAKI, Twin, additional HSP V1/V2 and DAKI variants, CHMax ALFA, Omega Classic and Power Star, Royal 999 and StarNet X5 variants, reversed-polarity Sunplus, PUB V2, DK V2, StarNet X5, and additional Muslim/Christian files.

### HiSilicon

- Convert and edit channel_list.xml files (and HiSilicon db files) inside the app.
- Ready files for HiSilicon and GX are coming soon.

### Coming soon

Device software

- Device software home card shown as coming soon.

## 🔒 التوافق والخصوصية / Compatibility and privacy

- الحد الأدنى Android 6.0 (API 23)، والإصدار المستهدف Android 16 (API 36).
- ملفات «ملفاتي» تبقى في التخزين الخاص بالتطبيق على الهاتف.
- التطبيق لا يرفع ملفات القنوات إلى خادم.
- عند أول تشغيل للتجربة بيسجّل الاسم ورقم الموبايل ونوع الجهاز وموديله وإصدار أندرويد ولغة الجهاز وبلده (من الشريحة أو الشبكة، ولو مش متاح من لغة الجهاز) — البيانات دي بتتخزن عند المطوّر للتفعيل والدعم بس، ومش بتتبعت لأي طرف تاني.

## 🧩 البناء من المصدر / Build from source

```bash
export ANDROID_HOME=/path/to/android-sdk
export KEYSTORE=/path/to/release-key.jks
export KEYSTORE_PASSWORD='your-keystore-password'
./build.sh
```

ابنِ بالأمر `./build.sh` — النسخة تأتي من ملف `VERSION`.
Build with `./build.sh` — the version comes from the `VERSION` file.

لا تضع ملف التوقيع أو كلمة مروره داخل GitHub أبداً.

### قائمة تحقق قبل النشر / Pre-publish checklist

1. حدّث ملف `VERSION` فقط، وخلّي `android:versionCode` و`versionName` في `AndroidManifest.xml` بنفس الرقم.
2. ابنِ بالأمر `./build.sh` بدون وسيط.
3. تأكد أن الـ APK المبني يحمل نفس نسخة `VERSION` و`apk_version` في `manifest.json`.
4. انشر إصدار GitHub وأرفق `SunplusEditor-v<version>.apk`.
5. حدّث `manifest.json` (`apk_version` و`apk_url` و`apk_sha256`) في نفس الالتزام، وبصمة الـ APK تُحسب من الملف المنشور فعلاً.
6. ضع وسم `v<version>` على الالتزام الصحيح.
7. لا تضع `min_version` أبداً على نسخة تم التراجع عنها أو إلغاؤها.

1. Bump `VERSION` only, and keep `android:versionCode`/`versionName` in `AndroidManifest.xml` at the same number (`build.sh` refuses to build if they differ).
2. Build with `./build.sh` (no version argument).
3. Check the built APK reports the same version as `VERSION` and `manifest.json` `apk_version`.
4. Publish the GitHub Release and attach `SunplusEditor-v<version>.apk`.
5. Update `manifest.json` (`apk_version`, `apk_url`, `apk_sha256`) in the same commit; hash the APK you actually published (download the release asset and hash it).
6. Tag `v<version>` on the right commit.
7. Never set `min_version` to a version that was just reverted or cancelled.

Note: `apk_sha256` is recorded for reference; the app does not verify it yet.

## 👨‍💻 المطور / Developer

احمد حسن

للإبلاغ عن مشكلة أو طلب ميزة، استخدم زر «إرسال تقرير للمطور» داخل التطبيق.
To report a problem or request a feature, use the “Send report to developer” button inside the app.

© جميع الحقوق محفوظة.

## 🔑 أكواد التفعيل (للمطور)

الكود مربوط برقم الجهاز اللي بيظهر تحت في الشاشة الرئيسية، ومتوقّع بالمفتاح الخاص `license-private.der`
(**ممنوع** يترفع على الريبو أو يتبعت لحد). على كمبيوتر عليه Java 17+:

```bash
java tools/LicenseGen.java license-private.der OFEY-A6YY L      # مدى الحياة
java tools/LicenseGen.java license-private.der OFEY-A6YY Y      # سنة
java tools/LicenseGen.java license-private.der OFEY-A6YY M      # شهر
java tools/LicenseGen.java license-private.der OFEY-A6YY D 1    # يوم (أي عدد أيام)
```

التحكم من `channel-files/manifest.json`: `licensing_enabled`، `trial_days`، `banned_devices`، `revoked_devices`، `stopped`.
