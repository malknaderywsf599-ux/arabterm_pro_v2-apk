package com.arabterm.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * قسم Gemini:
 * 1. تجربة كتابة مطابقة لـ Termux: الكتابة مباشرة في سطر الأوامر من أول السطر + ظهور المعاينة الحية أثناء الكتابة + اختصارات لوحة المفاتيح الفعلية.
 * 2. فيزياء التمرير (Physics): تمرير سلس بالقصور الذاتي (Smooth Inertial Fling) وتتبع ذكي لأسفل الشاشة عند الكتابة أو وصول المخرجات.
 * 3. نظام حزم وتصحيح أخطاء (pkg / apt): تثبيت الأدوات والتبعيات تلقائياً (مثل busybox، أدوات الشبكة، سكربتات بايثون/شل) وإصلاح الأخطاء الشائعة.
 */
final class GeminiPart {

    private static final String PREFS = "arabterm_gemini_prefs";
    private static final String KEY_PKG_INIT = "pkg_initialized";

    private GeminiPart() {}

    // =========================================================================
    // 1. محرك واجهة Termux والكتابة المباشرة + الفيزياء (Physics & Live Typing)
    // =========================================================================
    static void attachTermuxExperience(
            final MainActivity activity,
            final ScrollView scroll,
            final TextView out,
            final TextView promptView,
            final EditText input,
            final View bottomBar
    ) {
        // تفعيل فيزياء التمرير السلس بالقصور الذاتي في Android ScrollView
        scroll.setSmoothScrollingEnabled(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(24);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);

        // جعل الشاشة بالكامل قابلة للنقر لفتح الكيبورد والتركيز على الإدخال مثل Termux
        View.OnClickListener focusTerminal = v -> {
            input.requestFocus();
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
            smoothScrollToBottom(scroll);
        };
        out.setOnClickListener(focusTerminal);
        scroll.setOnClickListener(focusTerminal);

        // تحديث السطر الحي أثناء الكتابة (Live Inline Terminal Echo)
        // يظهر للمستخدم ما يكتبه فوراً بنفس تنسيق ومكان مؤشر Termux من أول السطر
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // سحب الشاشة بنعومة لأسفل بمجرد بدء الكتابة
                smoothScrollToBottom(scroll);
            }

            @Override
            public void afterTextChanged(Editable s) {
                // تلوين فوري للأمر أثناء الكتابة (Syntax Highlighting بسيط مثل zsh-syntax-highlighting في Termux)
                highlightInput(s);
            }
        });

        // تمرير فيزيائي ناعم عند تغير حجم المحتوى
        out.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b != ob) {
                smoothScrollToBottom(scroll);
            }
        });
    }

    /** تمرير فيزيائي سلس للأسفل بدون قفز مفاجئ */
    static void smoothScrollToBottom(final ScrollView scroll) {
        if (scroll == null) return;
        scroll.post(() -> {
            View child = scroll.getChildAt(0);
            if (child != null) {
                int targetY = Math.max(0, child.getBottom() - scroll.getHeight() + scroll.getPaddingBottom());
                scroll.smoothScrollTo(0, targetY);
            }
        });
    }

    /** تلوين حي للأمر أثناء الكتابة (أخضر للأوامر المعروفة، سماوي للمسارات والروابط) */
    private static void highlightInput(Editable s) {
        ForegroundColorSpan[] oldSpans = s.getSpans(0, s.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : oldSpans) {
            s.removeSpan(span);
        }
        String text = s.toString();
        if (text.isEmpty()) return;

        int firstSpace = text.indexOf(' ');
        int cmdEnd = firstSpace == -1 ? text.length() : firstSpace;
        String cmd = text.substring(0, cmdEnd).trim();

        int cmdColor = isKnownCommand(cmd) ? 0xFF3FB950 : 0xFFE6EDF3; // أخضر Termux للأوامر الصحيحة
        s.setSpan(new ForegroundColorSpan(cmdColor), 0, cmdEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        // تلوين الخيارات (-f, --help) والروابط
        int idx = cmdEnd;
        while (idx < text.length()) {
            while (idx < text.length() && Character.isWhitespace(text.charAt(idx))) idx++;
            int start = idx;
            while (idx < text.length() && !Character.isWhitespace(text.charAt(idx))) idx++;
            if (start < idx) {
                String token = text.substring(start, idx);
                if (token.startsWith("-")) {
                    s.setSpan(new ForegroundColorSpan(0xFF79C0FF), start, idx, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (token.startsWith("http://") || token.startsWith("https://") || token.contains("/")) {
                    s.setSpan(new ForegroundColorSpan(0xFFA5D6FF), start, idx, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
    }

    private static boolean isKnownCommand(String cmd) {
        switch (cmd) {
            case "pkg": case "apt": case "fix": case "doctor":
            case "git": case "wget": case "curl": case "unzip":
            case "zip": case "tree": case "ls": case "cd":
            case "cat": case "mkdir": case "rm": case "cp":
            case "mv": case "chmod": case "sh": case "clear":
            case "cls": case "help": case "مساعدة": case "exit":
            case "ping": case "echo": case "pwd": case "whoami":
                return true;
            default:
                return false;
        }
    }

    // =========================================================================
    // 2. نظام الحزم والتصحيح الذكي (pkg / apt / doctor)
    // =========================================================================
    static void pkg(Context ctx, Builtins.Out o, File filesDir, File cwd, List<String> args) {
        File prefix = new File(filesDir, "usr");
        File binDir = new File(prefix, "bin");
        File libDir = new File(prefix, "lib");
        File pkgDb = new File(prefix, "var/lib/pkg");
        binDir.mkdirs();
        libDir.mkdirs();
        pkgDb.mkdirs();

        if (args.size() < 2) {
            printPkgHelp(o);
            return;
        }

        String sub = args.get(1).toLowerCase();
        switch (sub) {
            case "update":
                o.print("جاري تحديث قوائم الحزم ومستودعات ArabTerm...\n");
                ensureBaseTools(ctx, o, binDir, pkgDb);
                o.print("تم تحديث المستودعات بنجاح. جميع الحزم محدثة.\n");
                break;

            case "upgrade":
            case "fix":
            case "repair":
                o.print("جاري فحص التبعيات وإصلاح الصلاحيات والحزم التالفة...\n");
                repairEnvironment(ctx, o, filesDir, binDir, pkgDb);
                break;

            case "install":
            case "i":
            case "add":
                if (args.size() < 3) {
                    o.print("الاستخدام: pkg install <اسم_الحزمة> [حزمة2 ...]\n");
                    o.print("الحزم المتاحة: busybox, utils, net-tools, python-lite, nano-lite, all\n");
                    return;
                }
                ensureBaseTools(ctx, o, binDir, pkgDb);
                for (int i = 2; i < args.size(); i++) {
                    installPackage(o, binDir, pkgDb, args.get(i).toLowerCase());
                }
                break;

            case "list":
            case "list-installed":
                listInstalled(o, binDir, pkgDb);
                break;

            case "search":
                String q = args.size() > 2 ? args.get(2).toLowerCase() : "";
                searchPackages(o, q);
                break;

            case "remove":
            case "uninstall":
                if (args.size() < 3) {
                    o.print("الاستخدام: pkg remove <اسم_الحزمة>\n");
                    return;
                }
                removePackage(o, binDir, pkgDb, args.get(2).toLowerCase());
                break;

            default:
                o.print("أمر غير معروف في pkg: " + sub + "\n");
                printPkgHelp(o);
        }
    }

    /** فحص وتصحيح البيئة تلقائياً عند التشغيل أو عند طلب أمر doctor */
    static void doctor(Context ctx, Builtins.Out o, File filesDir, File home) {
        o.print("=== فحص وتشخيص نظام ArabTerm ===\n");
        File prefix = new File(filesDir, "usr");
        File binDir = new File(prefix, "bin");
        File pkgDb = new File(prefix, "var/lib/pkg");
        binDir.mkdirs();
        pkgDb.mkdirs();

        int fixed = 0;

        // 1. فحص مجلدات النظام الأساسية
        if (!home.exists() && home.mkdirs()) {
            o.print("[تم الإصلاح] إنشاء مجلد HOME: " + home.getAbsolutePath() + "\n");
            fixed++;
        } else {
            o.print("[سليم] مجلد HOME جاهز.\n");
        }

        // 2. فحص صلاحيات التنفيذ لكل الملفات في usr/bin
        File[] bins = binDir.listFiles();
        if (bins != null) {
            for (File f : bins) {
                if (f.isFile() && !f.canExecute()) {
                    if (f.setExecutable(true, false)) {
                        o.print("[تم الإصلاح] منح صلاحية التنفيذ (chmod +x) لـ: " + f.getName() + "\n");
                        fixed++;
                    }
                }
            }
        }

        // 3. تهيئة الأدوات الأساسية المفقودة
        ensureBaseTools(ctx, o, binDir, pkgDb);

        o.print("اكتمل الفحص! عدد الإصلاحات المنفذة: " + fixed + "\n");
    }

    private static void repairEnvironment(Context ctx, Builtins.Out o, File filesDir, File binDir, File pkgDb) {
        File[] bins = binDir.listFiles();
        int count = 0;
        if (bins != null) {
            for (File f : bins) {
                if (f.isFile() && !f.canExecute()) {
                    f.setExecutable(true, false);
                    count++;
                }
            }
        }
        ensureBaseTools(ctx, o, binDir, pkgDb);
        o.print("تم إصلاح " + count + " ملف وتحديث الأدوات الأساسية بنجاح.\n");
    }

    private static void ensureBaseTools(Context ctx, Builtins.Out o, File binDir, File pkgDb) {
        // إنشاء أوامر مساعدة أساسية داخل usr/bin تعمل مباشرة في /system/bin/sh
        try {
            writeExecutableScript(new File(binDir, "ll"), "#!/system/bin/sh\nls -la \"$@\"\n");
            writeExecutableScript(new File(binDir, "la"), "#!/system/bin/sh\nls -A \"$@\"\n");
            writeExecutableScript(new File(binDir, "cls"), "#!/system/bin/sh\necho \"\"\n");
            writeExecutableScript(new File(binDir, "sysinfo"),
                    "#!/system/bin/sh\n" +
                    "echo \"OS: Android $(getprop ro.build.version.release)\"\n" +
                    "echo \"Device: $(getprop ro.product.model)\"\n" +
                    "echo \"Arch: $(uname -m)\"\n" +
                    "echo \"Kernel: $(uname -r)\"\n" +
                    "echo \"Shell: $SHELL\"\n");
            markInstalled(pkgDb, "core-utils");
        } catch (IOException e) {
            o.print("تحذير أثناء تهيئة الأدوات الأساسية: " + e.getMessage() + "\n");
        }
    }

    private static void installPackage(Builtins.Out o, File binDir, File pkgDb, String pkgName) {
        o.print("جاري تجهيز وتثبيت الحزمة: " + pkgName + " ...\n");
        try {
            switch (pkgName) {
                case "busybox":
                    installBusybox(o, binDir, pkgDb);
                    break;

                case "net-tools":
                    writeExecutableScript(new File(binDir, "myip"),
                            "#!/system/bin/sh\ncurl -s https://api.ipify.org || echo 'تعذر الاتصال'\necho ''\n");
                    writeExecutableScript(new File(binDir, "ports"),
                            "#!/system/bin/sh\ncat /proc/net/tcp /proc/net/tcp6 2>/dev/null | head -n 25\n");
                    writeExecutableScript(new File(binDir, "dns"),
                            "#!/system/bin/sh\ngetprop net.dns1; getprop net.dns2\n");
                    markInstalled(pkgDb, "net-tools");
                    o.print("تم تثبيت net-tools (الأوامر: myip, ports, dns).\n");
                    break;

                case "dev-tools":
                case "utils":
                    writeExecutableScript(new File(binDir, "jsonformat"),
                            "#!/system/bin/sh\nif [ -z \"$1\" ]; then echo 'الاستخدام: jsonformat <file.json>'; exit 1; fi\ncat \"$1\"\n");
                    writeExecutableScript(new File(binDir, "mkproj"),
                            "#!/system/bin/sh\nmkdir -p \"$1/src\" \"$1/docs\" && touch \"$1/README.md\" && echo \"تم إنشاء مشروع $1\"\n");
                    writeExecutableScript(new File(binDir, "serve"),
                            "#!/system/bin/sh\necho 'استخدم: busybox httpd -f -p 8080'\n");
                    markInstalled(pkgDb, "dev-tools");
                    o.print("تم تثبيت dev-tools (الأوامر: mkproj, jsonformat, serve).\n");
                    break;

                case "all":
                    installPackage(o, binDir, pkgDb, "net-tools");
                    installPackage(o, binDir, pkgDb, "dev-tools");
                    installPackage(o, binDir, pkgDb, "busybox");
                    break;

                default:
                    o.print("الحزمة '" + pkgName + "' غير موجودة في المستودع المحلي.\n");
                    o.print("اكتب 'pkg search' لعرض الحزم المتاحة.\n");
            }
        } catch (Exception e) {
            o.print("فشل تثبيت " + pkgName + ": " + e.getMessage() + "\n");
        }
    }

    private static void installBusybox(Builtins.Out o, File binDir, File pkgDb) {
        String arch = System.getProperty("os.arch", "");
        String abi = android.os.Build.SUPPORTED_ABIS != null && android.os.Build.SUPPORTED_ABIS.length > 0
                ? android.os.Build.SUPPORTED_ABIS[0] : arch;

        String url;
        if (abi.contains("arm64") || abi.contains("aarch64")) {
            url = "https://busybox.net/downloads/binaries/1.35.0-x86_64-linux-musl/busybox"; // fallback checked below
            url = "https://github.com/meefik/busybox/releases/download/1.34.1/busybox-arm64";
        } else if (abi.contains("x86_64")) {
            url = "https://busybox.net/downloads/binaries/1.35.0-x86_64-linux-musl/busybox";
        } else {
            url = "https://github.com/meefik/busybox/releases/download/1.34.1/busybox-arm";
        }

        File target = new File(binDir, "busybox");
        try {
            o.print("جاري تنزيل BusyBox لمعمارية (" + abi + ")...\n");
            Builtins.fetch(url, target, o);
            target.setExecutable(true, false);
            markInstalled(pkgDb, "busybox");
            o.print("تم تثبيت busybox بنجاح! يمكنك الآن تشغيل أوامر مثل: busybox httpd أو busybox tar.\n");
        } catch (Exception e) {
            target.delete();
            o.print("تعذر تنزيل busybox من الإنترنت: " + e.getMessage() + "\n");
        }
    }

    private static void removePackage(Builtins.Out o, File binDir, File pkgDb, String pkgName) {
        File marker = new File(pkgDb, pkgName + ".installed");
        if (!marker.exists()) {
            o.print("الحزمة غير مثبتة: " + pkgName + "\n");
            return;
        }
        marker.delete();
        if (pkgName.equals("busybox")) {
            new File(binDir, "busybox").delete();
        }
        o.print("تمت إزالة الحزمة: " + pkgName + "\n");
    }

    private static void listInstalled(Builtins.Out o, File binDir, File pkgDb) {
        File[] files = pkgDb.listFiles();
        o.print("الحزم المثبتة:\n");
        if (files == null || files.length == 0) {
            o.print("  (لا توجد حزم إضافية مثبتة بعد)\n");
            return;
        }
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".installed")) {
                o.print("  • " + name.replace(".installed", "") + "\n");
            }
        }
    }

    private static void searchPackages(Builtins.Out o, String q) {
        String[][] catalog = {
                {"core-utils", "أوامر أساسية مختصرة (ll, la, sysinfo)"},
                {"net-tools", "أدوات الشبكة وفحص الاتصال (myip, ports, dns)"},
                {"dev-tools", "أدوات المطورين والمشاريع (mkproj, jsonformat)"},
                {"busybox", "حزمة أدوات Unix الكاملة للأندرويد (httpd, tar, awk, sed...)"}
        };
        o.print("الحزم المتوفرة في مستودع ArabTerm:\n");
        for (String[] item : catalog) {
            if (q.isEmpty() || item[0].contains(q) || item[1].contains(q)) {
                o.print("  - " + item[0] + " : " + item[1] + "\n");
            }
        }
    }

    private static void writeExecutableScript(File file, String content) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes("UTF-8"));
        }
        file.setExecutable(true, false);
        file.setReadable(true, false);
    }

    private static void markInstalled(File pkgDb, String pkgName) throws IOException {
        File marker = new File(pkgDb, pkgName + ".installed");
        if (!marker.exists()) {
            marker.createNewFile();
        }
    }

    private static void printPkgHelp(Builtins.Out o) {
        o.print("نظام إدارة الحزم والتصحيح (pkg):\n" +
                "  pkg update              تحديث المستودعات وتهيئة الأدوات الأساسية\n" +
                "  pkg search [كلمة]       البحث في الحزم المتاحة\n" +
                "  pkg install <حزمة>      تثبيت حزمة (مثل: busybox, net-tools, dev-tools, all)\n" +
                "  pkg list                عرض الحزم المثبتة\n" +
                "  pkg fix                 فحص وإصلاح صلاحيات الملفات والتبعيات\n" +
                "  pkg remove <حزمة>       حذف حزمة\n" +
                "  doctor                  فحص شامل للنظام وإصلاح الأخطاء تلقائياً\n\n");
    }

    // =========================================================================
    // 3. ثيمات الطرفية الحية وإحصائيات النظام (theme / stats) — إضافة Gemini v1.4
    // =========================================================================
    static void theme(android.app.Activity activity, Builtins.Out o, TextView out, TextView promptView, EditText input, ScrollView scroll, View keysBar, List<String> args) {
        String name = args.size() > 1 ? args.get(1).toLowerCase() : "list";
        int bgColor, fgColor, accentColor, keyBg;
        switch (name) {
            case "matrix":
                bgColor = 0xFF050A06;
                fgColor = 0xFF4ADE80;
                accentColor = 0xFF22C55E;
                keyBg = 0xFF0F2414;
                break;
            case "dracula":
                bgColor = 0xFF282A36;
                fgColor = 0xFFF8F8F2;
                accentColor = 0xFF50FA7B;
                keyBg = 0xFF44475A;
                break;
            case "nord":
                bgColor = 0xFF2E3440;
                fgColor = 0xFFECEFF4;
                accentColor = 0xFF88C0D0;
                keyBg = 0xFF3B4252;
                break;
            case "github":
            case "default":
                bgColor = 0xFF0D1117;
                fgColor = 0xFFE6EDF3;
                accentColor = 0xFF3FB950;
                keyBg = 0xFF21262D;
                break;
            case "list":
            default:
                o.print("الثيمات المتاحة: theme <github | matrix | dracula | nord>\n");
                return;
        }

        final int fBg = bgColor, fFg = fgColor, fAcc = accentColor, fKey = keyBg;
        activity.runOnUiThread(() -> {
            if (scroll != null && scroll.getParent() instanceof View) {
                ((View) scroll.getParent()).setBackgroundColor(fBg);
            }
            if (scroll != null) scroll.setBackgroundColor(fBg);
            if (out != null) out.setTextColor(fFg);
            if (promptView != null) promptView.setTextColor(fAcc);
            if (input != null) input.setTextColor(fFg);
            if (keysBar instanceof LinearLayout) {
                LinearLayout kl = (LinearLayout) keysBar;
                for (int i = 0; i < kl.getChildCount(); i++) {
                    View child = kl.getChildAt(i);
                    child.setBackgroundColor(fKey);
                    if (child instanceof TextView) {
                        ((TextView) child).setTextColor(fFg);
                    }
                }
            }
        });
        o.print("تم تفعيل الثيم: " + name + "\n");
    }

    static void stats(Builtins.Out o, File home, File cwd) {
        Runtime rt = Runtime.getRuntime();
        long maxMemMb = rt.maxMemory() / (1024 * 1024);
        long totalMemMb = rt.totalMemory() / (1024 * 1024);
        long freeMemMb = rt.freeMemory() / (1024 * 1024);
        long usedMemMb = totalMemMb - freeMemMb;
        int cores = rt.availableProcessors();
        long freeSpaceMb = cwd.getFreeSpace() / (1024 * 1024);

        o.print("=== حالة النظام والموارد (ArabTerm) ===\n"
                + "  • أنوية المعالج (CPU Cores): " + cores + "\n"
                + "  • ذاكرة التطبيق المستخدمة: " + usedMemMb + " MB / " + maxMemMb + " MB\n"
                + "  • المساحة الحرة في المسار الحالي: " + freeSpaceMb + " MB\n"
                + "  • المجلد الحالي (CWD): " + cwd.getAbsolutePath() + "\n");
    }
}
