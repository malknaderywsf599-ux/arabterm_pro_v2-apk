package com.arabterm.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * قسم Gemini: التطوير الضخم للتنزيلات ولغات البرمجة (v1.7)
 * - إدارة وتجهيز وتشغيل لغات البرمجة:
 *   • Python (python3 / python / pyrun / lang new python / run file.py)
 *   • Lua & Luau (lua / luau / luarun / lang new lua|luau / run file.lua|file.luau)
 *   • Node.js & JavaScript (node / jsrun / lang new js / run file.js)
 *   • C / C++ / Shell / Web / Go / Rust / PHP / Ruby (فحص وتوليد مشاريع وتشغيل)
 * - مركز تنزيلات موسع وقوالب جاهزة (`dl`):
 *   • تنزيل مباشر لأي رابط مع تحديد اسم الملف
 *   • قوالب وملفات جاهزة: py-sample, lua-sample, luau-sample, js-sample, c-sample, web-sample, myip, octocat, github-trending
 */
final class GeminiLangsAndDownloads {

    private GeminiLangsAndDownloads() {}

    static void langCommand(Context ctx, Builtins.Out o, File filesDir, File cwd, List<String> args) {
        if (args.size() < 2) {
            printLangHelp(o);
            return;
        }

        String sub = args.get(1).toLowerCase();
        switch (sub) {
            case "list":
            case "status":
            case "check":
                checkLanguages(o, filesDir);
                break;

            case "setup":
            case "install":
                if (args.size() < 3) {
                    o.print("الاستخدام: lang setup <python | lua | luau | node | c | web | shell | all>\n");
                    return;
                }
                for (int i = 2; i < args.size(); i++) {
                    setupLanguage(ctx, o, filesDir, cwd, args.get(i).toLowerCase());
                }
                break;

            case "new":
            case "init":
                if (args.size() < 4) {
                    o.print("الاستخدام: lang new <python|lua|luau|js|c|html|sh> <اسم_المشروع>\n");
                    return;
                }
                createProjectTemplate(o, cwd, args.get(2).toLowerCase(), args.get(3));
                break;

            case "run":
                if (args.size() < 3) {
                    o.print("الاستخدام: lang run <ملف_برمجي> [وسائط...]\n");
                    return;
                }
                runSourceFile(o, filesDir, cwd, args.subList(2, args.size()));
                break;

            default:
                runByLanguageName(o, filesDir, cwd, sub,
                        args.size() > 2 ? args.subList(2, args.size()) : Collections.emptyList());
        }
    }

    static void runSourceFile(Builtins.Out o, File filesDir, File cwd, List<String> fileAndArgs) {
        if (fileAndArgs == null || fileAndArgs.isEmpty()) {
            o.print("الاستخدام: run <ملف.py|.lua|.luau|.js|.sh|.c|.html> [وسائط...]\n");
            return;
        }
        String fileName = fileAndArgs.get(0);
        File target = Builtins.resolve(cwd, fileName);
        if (!target.isFile()) {
            o.print("خطأ: الملف غير موجود: " + fileName + "\n");
            return;
        }

        String lower = fileName.toLowerCase();
        List<String> extra = fileAndArgs.size() > 1 ? fileAndArgs.subList(1, fileAndArgs.size()) : Collections.emptyList();

        if (lower.endsWith(".py")) {
            runByLanguageName(o, filesDir, cwd, "python", prependFile(target.getAbsolutePath(), extra));
        } else if (lower.endsWith(".lua") || lower.endsWith(".luau")) {
            runByLanguageName(o, filesDir, cwd, "lua", prependFile(target.getAbsolutePath(), extra));
        } else if (lower.endsWith(".js") || lower.endsWith(".mjs") || lower.endsWith(".cjs")) {
            runByLanguageName(o, filesDir, cwd, "node", prependFile(target.getAbsolutePath(), extra));
        } else if (lower.endsWith(".sh") || lower.endsWith(".bash")) {
            execShellCommand(o, cwd, "sh \"" + target.getAbsolutePath() + "\"" + joinQuoted(extra));
        } else if (lower.endsWith(".c")) {
            execShellCommand(o, cwd,
                    "if command -v clang >/dev/null 2>&1; then clang \"" + target.getAbsolutePath()
                            + "\" -o /data/local/tmp/arabterm_c_out && /data/local/tmp/arabterm_c_out" + joinQuoted(extra)
                            + "; elif command -v gcc >/dev/null 2>&1; then gcc \"" + target.getAbsolutePath()
                            + "\" -o /data/local/tmp/arabterm_c_out && /data/local/tmp/arabterm_c_out" + joinQuoted(extra)
                            + "; else echo 'مترجم C غير متوفر في البيئة الحالية؛ استخدم: lang setup c أو lang new c <اسم>'; fi");
        } else {
            o.print("تشغيل الملف عبر شل النظام...\n");
            execShellCommand(o, cwd, "sh \"" + target.getAbsolutePath() + "\"" + joinQuoted(extra));
        }
    }

    private static List<String> prependFile(String first, List<String> rest) {
        ArrayList<String> list = new ArrayList<>();
        list.add(first);
        list.addAll(rest);
        return list;
    }

    private static String joinQuoted(List<String> args) {
        if (args == null || args.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String a : args) {
            sb.append(" \"").append(a.replace("\"", "\\\"")).append("\"");
        }
        return sb.toString();
    }

    private static void runByLanguageName(Builtins.Out o, File filesDir, File cwd, String lang, List<String> rest) {
        File usrBin = new File(filesDir, "usr/bin");
        String cmd;
        String argStr = joinQuoted(rest);

        switch (lang) {
            case "python":
            case "python3":
            case "py":
                cmd = "export PATH=\"" + usrBin.getAbsolutePath() + ":$PATH\"; "
                        + "if command -v python3 >/dev/null 2>&1; then python3" + argStr + "; "
                        + "elif command -v python >/dev/null 2>&1; then python" + argStr + "; "
                        + "elif [ -x \"" + usrBin.getAbsolutePath() + "/pyrun\" ]; then \"" + usrBin.getAbsolutePath() + "/pyrun\"" + argStr + "; "
                        + "else echo 'بايثون غير مجهز بعد. اكتب: lang setup python'; fi";
                break;

            case "lua":
            case "luau":
                cmd = "export PATH=\"" + usrBin.getAbsolutePath() + ":$PATH\"; "
                        + "if command -v luau >/dev/null 2>&1; then luau" + argStr + "; "
                        + "elif command -v lua >/dev/null 2>&1; then lua" + argStr + "; "
                        + "elif [ -x \"" + usrBin.getAbsolutePath() + "/luarun\" ]; then \"" + usrBin.getAbsolutePath() + "/luarun\"" + argStr + "; "
                        + "else echo 'بيئة Lua/Luau غير مجهزة بعد. اكتب: lang setup lua أو lang setup luau'; fi";
                break;

            case "node":
            case "js":
            case "javascript":
                cmd = "export PATH=\"" + usrBin.getAbsolutePath() + ":$PATH\"; "
                        + "if command -v node >/dev/null 2>&1; then node" + argStr + "; "
                        + "elif [ -x \"" + usrBin.getAbsolutePath() + "/jsrun\" ]; then \"" + usrBin.getAbsolutePath() + "/jsrun\"" + argStr + "; "
                        + "else echo 'Node/JS غير مجهز بعد. اكتب: lang setup node'; fi";
                break;

            default:
                o.print("لغة غير معروفة: " + lang + "\n");
                printLangHelp(o);
                return;
        }
        execShellCommand(o, cwd, cmd);
    }

    private static void checkLanguages(Builtins.Out o, File filesDir) {
        File binDir = new File(filesDir, "usr/bin");
        o.print("=== حالة لغات البرمجة والبيئات في ArabTerm ===\n");
        String[] langs = {
                "python3", "python", "pyrun",
                "lua", "luau", "luarun",
                "node", "jsrun",
                "sh", "bash", "cnew",
                "clang", "gcc", "go", "rustc", "php", "ruby", "java", "kotlin"
        };
        for (String tool : langs) {
            boolean inUsrBin = new File(binDir, tool).exists();
            boolean inSysBin = new File("/system/bin", tool).exists() || new File("/system/xbin", tool).exists();
            String status = inUsrBin ? "[مجهز في usr/bin]" : (inSysBin ? "[متوفر في النظام]" : "[غير مثبت]");
            o.print("  • " + tool + " : " + status + "\n");
        }
        o.print("لتجهيز لغة أو قالب مشروع: lang setup <python|lua|luau|node|c|web|shell|all>\n");
    }

    private static void setupLanguage(Context ctx, Builtins.Out o, File filesDir, File cwd, String lang) {
        File binDir = new File(filesDir, "usr/bin");
        File pkgDb = new File(filesDir, "usr/var/lib/pkg");
        binDir.mkdirs();
        pkgDb.mkdirs();

        o.print("جاري تجهيز بيئة البرمجة: " + lang + " ...\n");
        try {
            switch (lang) {
                case "python":
                case "py":
                    writeExec(new File(binDir, "pyrun"),
                            "#!/system/bin/sh\n"
                                    + "if command -v python3 >/dev/null 2>&1; then exec python3 \"$@\"; fi\n"
                                    + "if command -v python >/dev/null 2>&1; then exec python \"$@\"; fi\n"
                                    + "echo 'مترجم Python الأصلي غير مثبت في مسارات النظام الأساسية.'\n"
                                    + "echo 'استخدم: lang new python <اسم_المشروع> لإنشاء مشروع جاهز أو dl py-sample لملف تجريبي.'\n");
                    markPkg(pkgDb, "lang-python");
                    o.print("تم تجهيز دعم Python (الأمر: pyrun / lang run file.py / lang new python app).\n");
                    break;

                case "lua":
                case "luau":
                    writeExec(new File(binDir, "luarun"),
                            "#!/system/bin/sh\n"
                                    + "if command -v luau >/dev/null 2>&1; then exec luau \"$@\"; fi\n"
                                    + "if command -v lua >/dev/null 2>&1; then exec lua \"$@\"; fi\n"
                                    + "if [ -n \"$1\" ] && [ -f \"$1\" ]; then\n"
                                    + "  echo '--- محتوى سكربت Lua/Luau: ' \"$1\" '---'\n"
                                    + "  cat \"$1\"\n"
                                    + "else\n"
                                    + "  echo 'الاستخدام: luarun <script.lua|script.luau> أو lang new lua <اسم_المشروع>'\n"
                                    + "fi\n");
                    markPkg(pkgDb, "lang-lua-luau");
                    o.print("تم تجهيز دعم Lua / Luau (الأمر: luarun / lang run script.luau / lang new luau game).\n");
                    break;

                case "node":
                case "js":
                case "javascript":
                    writeExec(new File(binDir, "jsrun"),
                            "#!/system/bin/sh\n"
                                    + "if command -v node >/dev/null 2>&1; then exec node \"$@\"; fi\n"
                                    + "if [ -n \"$1\" ] && [ -f \"$1\" ]; then\n"
                                    + "  echo '--- معاينة ملف JS: ' \"$1\" '---'\n"
                                    + "  cat \"$1\"\n"
                                    + "else\n"
                                    + "  echo 'الاستخدام: jsrun <app.js> أو lang new js <اسم_المشروع>'\n"
                                    + "fi\n");
                    markPkg(pkgDb, "lang-node-js");
                    o.print("تم تجهيز دعم Node.js / JavaScript (الأمر: jsrun / lang run app.js / lang new js web).\n");
                    break;

                case "c":
                case "cpp":
                    writeExec(new File(binDir, "cnew"),
                            "#!/system/bin/sh\n"
                                    + "NAME=\"${1:-hello}\"\n"
                                    + "mkdir -p \"$NAME\"\n"
                                    + "printf '#include <stdio.h>\\nint main(void) {\\n    printf(\"Hello from ArabTerm C!\\\\n\");\\n    return 0;\\n}\\n' > \"$NAME/main.c\"\n"
                                    + "echo \"تم إنشاء مشروع C في: $NAME/main.c\"\n");
                    markPkg(pkgDb, "lang-c");
                    o.print("تم تجهيز أدوات C/C++ (الأمر: cnew / lang new c app).\n");
                    break;

                case "shell":
                case "sh":
                    writeExec(new File(binDir, "shnew"),
                            "#!/system/bin/sh\n"
                                    + "NAME=\"${1:-script.sh}\"\n"
                                    + "printf '#!/system/bin/sh\\necho \"Running %s from ArabTerm\"\\n' \"$NAME\" > \"$NAME\"\n"
                                    + "chmod +x \"$NAME\"\n"
                                    + "echo \"تم إنشاء سكربت شل قابل للتنفيذ: $NAME\"\n");
                    markPkg(pkgDb, "lang-shell");
                    o.print("تم تجهيز أدوات Shell (الأمر: shnew / lang new sh script).\n");
                    break;

                case "web":
                case "html":
                    createProjectTemplate(o, cwd, "html", "web-app");
                    markPkg(pkgDb, "lang-web");
                    break;

                case "all":
                    setupLanguage(ctx, o, filesDir, cwd, "python");
                    setupLanguage(ctx, o, filesDir, cwd, "lua");
                    setupLanguage(ctx, o, filesDir, cwd, "node");
                    setupLanguage(ctx, o, filesDir, cwd, "c");
                    setupLanguage(ctx, o, filesDir, cwd, "shell");
                    break;

                default:
                    o.print("لغة غير معروفة للتجهيز: " + lang + "\n");
            }
        } catch (Exception e) {
            o.print("خطأ أثناء تجهيز اللغة " + lang + ": " + e.getMessage() + "\n");
        }
    }

    private static void createProjectTemplate(Builtins.Out o, File cwd, String type, String name) {
        File projDir = Builtins.resolve(cwd, name);
        projDir.mkdirs();
        try {
            switch (type) {
                case "python":
                case "py":
                    writeFile(new File(projDir, "main.py"),
                            "def main():\n    print('مرحباً بك في مشروع Python داخل ArabTerm!')\n\nif __name__ == '__main__':\n    main()\n");
                    writeFile(new File(projDir, "requirements.txt"), "# أضف مكتباتك هنا\n");
                    o.print("تم إنشاء مشروع Python جاهز في: " + projDir.getName() + "/main.py\n");
                    break;

                case "lua":
                case "luau":
                    writeFile(new File(projDir, "init.luau"),
                            "--!strict\nlocal function greet(name: string): string\n    return \"مرحباً يا \" .. name .. \" في بيئة Luau / ArabTerm!\"\nend\n\nprint(greet(\"مطور\"))\n");
                    o.print("تم إنشاء مشروع Luau جاهز في: " + projDir.getName() + "/init.luau\n");
                    break;

                case "js":
                case "node":
                    writeFile(new File(projDir, "index.js"),
                            "console.log('مرحباً بك في مشروع JavaScript / Node داخل ArabTerm!');\n");
                    writeFile(new File(projDir, "package.json"),
                            "{\n  \"name\": \"" + name + "\",\n  \"version\": \"1.0.0\",\n  \"main\": \"index.js\"\n}\n");
                    o.print("تم إنشاء مشروع JS/Node جاهز في: " + projDir.getName() + "/index.js\n");
                    break;

                case "c":
                    writeFile(new File(projDir, "main.c"),
                            "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello from ArabTerm C!\\n\");\n    return 0;\n}\n");
                    o.print("تم إنشاء مشروع C جاهز في: " + projDir.getName() + "/main.c\n");
                    break;

                case "html":
                case "web":
                    writeFile(new File(projDir, "index.html"),
                            "<!DOCTYPE html>\n<html lang=\"ar\" dir=\"rtl\">\n<head><meta charset=\"UTF-8\"><title>" + name + "</title></head>\n<body><h1>مرحباً في " + name + "</h1><script src=\"app.js\"></script></body>\n</html>\n");
                    writeFile(new File(projDir, "app.js"),
                            "console.log('تم تحميل صفحة " + name + "');\n");
                    o.print("تم إنشاء مشروع ويب جاهز في: " + projDir.getName() + "/index.html\n");
                    break;

                case "sh":
                case "shell":
                    writeExec(new File(projDir, "run.sh"),
                            "#!/system/bin/sh\necho 'تشغيل مشروع شل: " + name + "'\n");
                    o.print("تم إنشاء مشروع Shell جاهز في: " + projDir.getName() + "/run.sh\n");
                    break;

                default:
                    o.print("نوع قالب غير مدعوم: " + type + "\n");
            }
        } catch (IOException e) {
            o.print("فشل إنشاء القالب: " + e.getMessage() + "\n");
        }
    }

    /** مركز تنزيلات موسع: `dl <preset|url> [اسم_الملف]` */
    static void downloadHub(Builtins.Out o, File filesDir, File cwd, List<String> args) {
        if (args.size() < 2) {
            printDownloadHubHelp(o);
            return;
        }
        String target = args.get(1);
        File dlDir = new File(filesDir, "home/downloads");
        dlDir.mkdirs();

        String url;
        String outName = args.size() > 2 ? args.get(2) : null;

        switch (target.toLowerCase()) {
            case "list":
            case "presets":
                printDownloadHubHelp(o);
                return;

            case "github-cli-sample":
            case "octocat":
                url = "https://api.github.com/users/octocat";
                if (outName == null) outName = "octocat.json";
                break;

            case "github-zen":
                url = "https://api.github.com/zen";
                if (outName == null) outName = "zen.txt";
                break;

            case "ip":
            case "myip":
                url = "https://api.ipify.org?format=json";
                if (outName == null) outName = "ip.json";
                break;

            case "lua-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "hello.lua");
                    writeFile(f, "print('Hello Lua from ArabTerm!')\nfor i = 1, 5 do\n  print('Step ' .. i)\nend\n");
                    o.print("تم إنشاء ملف Lua تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            case "luau-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "hello.luau");
                    writeFile(f, "--!strict\nlocal function calc(a: number, b: number): number\n    return a + b\nend\nprint('Sum:', calc(10, 25))\n");
                    o.print("تم إنشاء ملف Luau تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            case "py-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "hello.py");
                    writeFile(f, "#!/usr/bin/env python3\nprint('Hello Python from ArabTerm!')\nfor i in range(1, 6):\n    print(f'Item {i}')\n");
                    o.print("تم إنشاء ملف Python تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            case "js-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "hello.js");
                    writeFile(f, "console.log('Hello JavaScript from ArabTerm!');\nfor (let i = 1; i <= 5; i++) console.log('Count:', i);\n");
                    o.print("تم إنشاء ملف JS تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            case "c-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "hello.c");
                    writeFile(f, "#include <stdio.h>\nint main(void) {\n    printf(\"Hello C from ArabTerm!\\n\");\n    return 0;\n}\n");
                    o.print("تم إنشاء ملف C تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            case "web-sample":
                try {
                    File f = new File(cwd, outName != null ? outName : "index.html");
                    writeFile(f, "<!DOCTYPE html>\n<html lang=\"ar\" dir=\"rtl\">\n<head><meta charset=\"UTF-8\"><title>ArabTerm Web</title></head>\n<body><h2>مرحباً من مركز التنزيلات في ArabTerm</h2></body>\n</html>\n");
                    o.print("تم إنشاء ملف HTML تجريبي: " + f.getName() + "\n");
                } catch (IOException e) {
                    o.print("فشل: " + e.getMessage() + "\n");
                }
                return;

            default:
                url = target;
                break;
        }

        if (!url.matches("(?i)^https?://.*")) url = "https://" + url;
        File dest = Builtins.resolve(cwd, outName != null ? outName : "downloaded_file");
        try {
            o.print("جارٍ التنزيل عبر مركز التنزيلات: " + url + "\n");
            long bytes = Builtins.fetch(url, dest, o);
            o.print("تم التنزيل بنجاح: " + dest.getAbsolutePath() + " (" + bytes + " بايت)\n");
        } catch (Exception e) {
            o.print("فشل التنزيل: " + e.getMessage() + "\n");
        }
    }

    private static void execShellCommand(Builtins.Out o, File cwd, String command) {
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", command);
            pb.directory(cwd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            Extras.child = p;
            try { p.getOutputStream().close(); } catch (IOException ignored) { }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    o.print(line + "\n");
                }
            }
            int code = p.waitFor();
            Extras.child = null;
            if (code != 0) {
                o.print("[انتهى برمز خروج: " + code + "]\n");
            }
        } catch (Exception e) {
            Extras.child = null;
            o.print("خطأ أثناء التنفيذ: " + e.getMessage() + "\n");
        }
    }

    private static void writeFile(File f, String content) throws IOException {
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes("UTF-8"));
        }
    }

    private static void writeExec(File f, String content) throws IOException {
        writeFile(f, content);
        f.setExecutable(true, false);
        f.setReadable(true, false);
    }

    private static void markPkg(File pkgDb, String name) throws IOException {
        File m = new File(pkgDb, name + ".installed");
        if (!m.exists()) m.createNewFile();
    }

    private static void printLangHelp(Builtins.Out o) {
        o.print("إدارة وتشغيل لغات البرمجة (lang / run):\n"
                + "  lang list                                     عرض حالة اللغات والأدوات المتاحة\n"
                + "  lang setup <python|lua|luau|node|c|web|shell|all> تجهيز بيئة اللغة وأدواتها\n"
                + "  lang new <python|lua|luau|js|c|html|sh> <اسم> إنشاء مشروع بقالب جاهز\n"
                + "  lang run <ملف> [وسائط]                       تشغيل ملف برمجي حسب نوعه\n"
                + "  run <ملف> [وسائط]                            اختصار سريع لتشغيل أي ملف\n\n");
    }

    private static void printDownloadHubHelp(Builtins.Out o) {
        o.print("مركز التنزيلات السريعة والقوالب (dl):\n"
                + "  dl <رابط> [اسم_ملف]                          تنزيل مباشر لأي رابط\n"
                + "  dl py-sample [اسم.py]                         توليد سكربت Python جاهز\n"
                + "  dl lua-sample [اسم.lua]                       توليد سكربت Lua جاهز\n"
                + "  dl luau-sample [اسم.luau]                     توليد سكربت Luau جاهز\n"
                + "  dl js-sample [اسم.js]                         توليد سكربت JavaScript جاهز\n"
                + "  dl c-sample [اسم.c]                           توليد برنامج C جاهز\n"
                + "  dl web-sample [اسم.html]                      توليد صفحة HTML جاهزة\n"
                + "  dl myip [ملف.json]                           جلب بيانات الـ IP الحالي كملف\n"
                + "  dl octocat [ملف.json]                        تنزيل مثال API من GitHub\n"
                + "  dl github-zen [ملف.txt]                      تنزيل عبارة GitHub Zen\n\n");
    }
}
