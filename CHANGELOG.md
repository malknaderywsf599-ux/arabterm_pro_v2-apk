# سجل التغييرات

## v1.0 (الأساس)
- shell أندرويد، git clone من GitHub، wget، curl، unzip، أزرار سريعة.

## v1.1 — Claude
- جديد: `Extras.java` فيه zip و tree وإكمال TAB.
- ربط في `MainActivity.java`: حالتا `zip` و`tree`، وزر TAB صار يكمل أسماء الملفات (وإن لم يجد تطابقًا يدرج مسافة جدولة كما كان).
- `strings.xml`: سطرا مساعدة جديدان.

## v1.2 — Gemini
- جديد: `GeminiPart.java` يضيف تجربة Termux الحية، فيزياء التمرير الناعم (Smooth Physics Scrolling)، ونظام الحزم والتصحيح (`pkg` / `apt` / `doctor`).
- تحديث `activity_main.xml`: دمج سطر الإدخال (`~ $`) داخل شاشة الطرفية مباشرة من أول السطر بدون صندوق منفصل أو زر "إرسال" تقليدي، مع تلوين فوري للأوامر أثناء الكتابة.
- ربط في `MainActivity.java`: تفعيل `GeminiPart.attachTermuxExperience` وإضافة أوامر `pkg` و`apt` و`doctor`.
- `strings.xml`: إضافة شرح أوامر `pkg` و`doctor` في المساعدة.

## v1.3 — دمج Claude (Gemini + Claude)
- دمج `GeminiPart.java` (pkg / apt / doctor، الواجهة الحية، التمرير) مع `Viewer.java` (view) وسجل الأوامر المحفوظ (history). لم يُحذف أي شيء من الطرفين.
- إصلاح تجميع في `GeminiPart.java`: كانت علامات `\n` داخل النصوص قد تحوّلت إلى أسطر حقيقية وعلامات الاقتباس داخل سكربتات shell غير مهرَّبة، فكان الملف لا يُترجم. أُعيدت إلى `\n` و`\"` فقط، والمنطق كما هو.
- `activity_main.xml`: حُذف `textVisiblePassword` من حقل الإدخال (يجبر بعض لوحات المفاتيح على الإنجليزية فقط)، وأُبقي باقي تصميم Gemini.
- ملاحظة: في `installBusybox` سطر رابط قديم يُستبدل مباشرة بعده (لم يُلمس). وروابط تنزيل busybox خارجية وقد لا تعمل دائمًا.

## v1.4 — Gemini
- إضافات في `GeminiPart.java`: دعم أمر `theme` لتغيير ألوان الطرفية فوراً (`github`, `matrix`, `dracula`, `nord`) وأمر `stats` لعرض حالة المعالج والذاكرة والمساحة الحرة، مع الحفاظ الكامل على سطر الإدخال المباشر من أول السطر والتمرير السلس وأوامر `pkg` و`doctor` و`Viewer` و`history`.
- ربط في `MainActivity.java`: حالتا `theme` و`stats`، وتحديث قائمة المساعدة في `strings.xml`.

## v1.5 — Claude
- جديد: `Clip.java` — الأمر `copy <ملف>` ينسخ محتوى الملف كله إلى الحافظة (حتى 500 KB) بدل التحديد اليدوي.
- ربط في `MainActivity.java`: حالة `copy`، وسطر مساعدة في `strings.xml`.
- فُحص كود Gemini v1.4 (theme / stats) فلم تظهر أخطاء صياغة، وبقي كما هو بدون تعديل.

## v1.7 — Gemini (تطوير ضخم: لغات البرمجة والتنزيلات والملف الجديد)
- جديد: `GeminiLangsAndDownloads.java` يضيف:
  1. دعم وإدارة وتشغيل لغات البرمجة (`lang` / `run`): فحص حالة الأدوات (`python3`, `python`, `lua`, `luau`, `node`, `sh`, `bash`, `clang`, `gcc`, `go`, `rustc`, `php`, `ruby`, `java`, `kotlin`)، تجهيز بيئات اللغات وأدوات التشغيل (`pyrun`, `luarun`, `jsrun`, `cnew`, `shnew`)، إنشاء مشاريع بقوالب جاهزة (`python`, `lua`/`luau`, `js`/`node`, `c`, `html`, `sh`)، وتشغيل الملفات البرمجية تلقائياً حسب امتدادها عبر `run <ملف>` أو `lang run <ملف>`.
  2. مركز تنزيلات موسع (`dl`): تنزيل مباشر لأي رابط وتوليد/تنزيل قوالب وملفات تجريبية (`py-sample`, `lua-sample`, `luau-sample`, `js-sample`, `c-sample`, `web-sample`, `myip`, `octocat`, `github-zen`).
- ربط في `MainActivity.java`: إضافة أوامر `lang` و`run` و`dl` دون حذف أي ميزة أو ملف سابق.
- تحديث `strings.xml`: إضافة أوامر `lang` و`run` و`dl` في قائمة المساعدة.

## v1.8 — Claude (آخر تطوير)
- فُحص `GeminiLangsAndDownloads.java` (lang / run / dl): لا أخطاء صياغة ولا استيرادات ناقصة، وبقي كما هو عدا إصلاح صغير في `execShellCommand`.
- إصلاح: أوامر `run` و`lang` كان يمكن أن "تعلق" للأبد (سكربت بلا نهاية، أو برنامج ينتظر إدخالًا)، ولا يوقفها Ctrl+C. الآن: تُغلق مدخلات العملية (stdin) فتنتهي بدل التعليق، ويوقفها Ctrl+C. (`Extras.child` و`Extras.killChild()` و`interrupt()`.)
- README: أُضيف قسم بكل الأوامر والقيود المعروفة.

## v1.9 — Claude
- جديد: `ClaudePro.java` — أوامر `grep` (‎-i ‎-n ‎-r ‎-l) و`find` (‎-name ‎-type) و`hash` (md5/sha1/sha256) و`calc` (آلة حاسبة) و`json` (تنسيق) و`alias`/`unalias` (اختصارات محفوظة لأوامر الـ shell) و`apkzip` (يجهّز المشروع بدون build/.git لموقع التحويل).
- ربط في `MainActivity.java`: سطور داخل `default:` فقط (لم يُحذف أو يُعدَّل أي سطر موجود)، وسطور مساعدة في `strings.xml`.
- `.github/workflows/build.yml`: أُضيفت صلاحية `contents: write` وخطوة تنشر الـ APK في Releases (كل الخطوات القديمة كما هي)، ليستعملها موقع `zip2apk.html`.
- جديد: `zip2apk.html` — موقع يحوّل مشروع .zip إلى APK عبر GitHub Actions (انظر README).
- لم يُحذف أي ملف أو كود.
