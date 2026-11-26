package com.arabterm.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** قسم Claude v1.9: grep · find · hash · calc · json · alias · apkzip */
final class ClaudePro {
    private ClaudePro() {}

    static boolean handles(String cmd) {
        switch (cmd) {
            case "grep": case "find": case "hash": case "calc":
            case "json": case "alias": case "unalias": case "apkzip":
                return true;
            default:
                return false;
        }
    }

    static void run(Context c, Builtins.Out o, File cwd, List<String> a) {
        try {
            switch (a.get(0)) {
                case "grep": grep(o, cwd, a); break;
                case "find": find(o, cwd, a); break;
                case "hash": hash(o, cwd, a); break;
                case "calc": calc(o, a); break;
                case "json": json(o, cwd, a); break;
                case "alias": alias(c, o, a); break;
                case "unalias": unalias(c, o, a); break;
                case "apkzip": apkzip(o, cwd, a); break;
                default: break;
            }
        } catch (Exception e) {
            o.print("خطأ: " + e.getMessage() + "\n");
        }
    }

    // ---------- grep ----------
    private static void grep(Builtins.Out o, File cwd, List<String> a) throws IOException {
        boolean ci = false, num = false, rec = false, names = false;
        List<String> rest = new ArrayList<>();
        for (int i = 1; i < a.size(); i++) {
            String s = a.get(i);
            if (s.length() > 1 && s.charAt(0) == '-' && rest.isEmpty()) {
                for (char ch : s.substring(1).toCharArray()) {
                    if (ch == 'i') ci = true;
                    else if (ch == 'n') num = true;
                    else if (ch == 'r' || ch == 'R') rec = true;
                    else if (ch == 'l') names = true;
                }
            } else rest.add(s);
        }
        if (rest.isEmpty()) {
            o.print("الاستخدام: grep [-i -n -r -l] <نمط> [ملفات أو مجلدات...]\n");
            return;
        }
        Pattern p;
        try {
            p = Pattern.compile(rest.get(0), ci ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
        } catch (PatternSyntaxException e) {
            p = Pattern.compile(Pattern.quote(rest.get(0)), ci ? Pattern.CASE_INSENSITIVE : 0);
        }
        List<File> targets = new ArrayList<>();
        if (rest.size() == 1) targets.add(cwd);
        for (int i = 1; i < rest.size(); i++) targets.add(Builtins.resolve(cwd, rest.get(i)));
        int[] count = {0};
        boolean multi = rec || targets.size() > 1 || (targets.size() == 1 && targets.get(0).isDirectory());
        for (File t : targets) grepIn(o, t, p, num, rec || rest.size() == 1, names, multi, count, cwd);
        if (count[0] == 0) o.print("(لا نتائج)\n");
        else if (count[0] >= 300) o.print("… اقتُطعت النتائج عند 300 سطر\n");
    }

    private static void grepIn(Builtins.Out o, File f, Pattern p, boolean num, boolean rec,
                               boolean names, boolean multi, int[] count, File cwd) throws IOException {
        if (count[0] >= 300 || Builtins.cancelled) return;
        if (f.isDirectory()) {
            File[] c = f.listFiles();
            if (c == null || !rec) return;
            java.util.Arrays.sort(c);
            for (File x : c) {
                if (x.getName().startsWith(".git") || x.getName().equals("build")) continue;
                grepIn(o, x, p, num, rec, names, multi, count, cwd);
            }
            return;
        }
        if (!f.isFile() || f.length() > 5_000_000 || isBinary(f)) return;
        String rel = f.getAbsolutePath().startsWith(cwd.getAbsolutePath() + "/")
                ? f.getAbsolutePath().substring(cwd.getAbsolutePath().length() + 1) : f.getPath();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && count[0] < 300) {
                n++;
                if (!p.matcher(line).find()) continue;
                count[0]++;
                if (names) {
                    o.print(rel + "\n");
                    break;
                }
                o.print((multi ? rel + ":" : "") + (num ? n + ":" : "") + line + "\n");
            }
        }
    }

    private static boolean isBinary(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[512];
            int n = in.read(b);
            for (int i = 0; i < n; i++) if (b[i] == 0) return true;
        } catch (IOException ignored) { }
        return false;
    }

    // ---------- find ----------
    private static void find(Builtins.Out o, File cwd, List<String> a) {
        File root = cwd;
        Pattern name = null;
        char type = 0;
        for (int i = 1; i < a.size(); i++) {
            String s = a.get(i);
            if (s.equals("-name") && i + 1 < a.size()) name = glob(a.get(++i));
            else if (s.equals("-type") && i + 1 < a.size()) type = a.get(++i).charAt(0);
            else if (!s.startsWith("-")) root = Builtins.resolve(cwd, s).toPath().normalize().toFile();
        }
        int[] n = {0};
        findWalk(o, root, name, type, n, 0);
        o.print(n[0] == 0 ? "(لا نتائج)\n" : n[0] >= 500 ? "… اقتُطعت النتائج عند 500\n" : "");
    }

    private static void findWalk(Builtins.Out o, File d, Pattern name, char type, int[] n, int depth) {
        if (n[0] >= 500 || depth > 12 || Builtins.cancelled) return;
        File[] c = d.listFiles();
        if (c == null) return;
        java.util.Arrays.sort(c);
        for (File x : c) {
            boolean ok = (name == null || name.matcher(x.getName()).matches())
                    && (type == 0 || (type == 'd') == x.isDirectory());
            if (ok && n[0] < 500) {
                n[0]++;
                o.print(x.getAbsolutePath() + (x.isDirectory() ? "/" : "") + "\n");
            }
            if (x.isDirectory() && !isLink(x)) findWalk(o, x, name, type, n, depth + 1);
        }
    }

    private static boolean isLink(File f) {
        try {
            return !f.getCanonicalPath().equals(new File(f.getParentFile().getCanonicalFile(), f.getName()).getPath());
        } catch (IOException e) {
            return true;
        }
    }

    private static Pattern glob(String g) {
        StringBuilder sb = new StringBuilder();
        for (char ch : g.toCharArray()) {
            if (ch == '*') sb.append(".*");
            else if (ch == '?') sb.append('.');
            else sb.append(Pattern.quote(String.valueOf(ch)));
        }
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
    }

    // ---------- hash ----------
    private static void hash(Builtins.Out o, File cwd, List<String> a) throws Exception {
        String algo = "SHA-256";
        int i = 1;
        if (a.size() > 2) {
            String x = a.get(1).toLowerCase();
            if (x.equals("md5")) { algo = "MD5"; i = 2; }
            else if (x.equals("sha1")) { algo = "SHA-1"; i = 2; }
            else if (x.equals("sha256")) { i = 2; }
        }
        if (i >= a.size()) {
            o.print("الاستخدام: hash [md5|sha1|sha256] <ملف...>\n");
            return;
        }
        for (; i < a.size(); i++) {
            File f = Builtins.resolve(cwd, a.get(i));
            if (!f.isFile()) {
                o.print("غير موجود: " + a.get(i) + "\n");
                continue;
            }
            MessageDigest md = MessageDigest.getInstance(algo);
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[16384];
                int r;
                while ((r = in.read(b)) > 0) md.update(b, 0, r);
            }
            StringBuilder hex = new StringBuilder();
            for (byte x : md.digest()) hex.append(String.format("%02x", x));
            o.print(hex + "  " + a.get(i) + "\n");
        }
    }

    // ---------- calc ----------
    private static void calc(Builtins.Out o, List<String> a) {
        if (a.size() < 2) {
            o.print("الاستخدام: calc <تعبير>   مثال: calc 2*(3+4)^2 / sqrt(16)\n");
            return;
        }
        String expr = String.join(" ", a.subList(1, a.size()));
        try {
            double v = new Calc(expr).parse();
            o.print((v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf((long) v) : String.valueOf(v)) + "\n");
        } catch (RuntimeException e) {
            o.print("تعبير غير صالح: " + e.getMessage() + "\n");
        }
    }

    private static final class Calc {
        private final String s;
        private int pos = -1, ch;

        Calc(String s) { this.s = s; }

        private void next() { ch = ++pos < s.length() ? s.charAt(pos) : -1; }

        private boolean eat(int c) {
            while (ch == ' ') next();
            if (ch == c) { next(); return true; }
            return false;
        }

        double parse() {
            next();
            double v = expr();
            if (pos < s.length()) throw new RuntimeException("حرف غير متوقع '" + (char) ch + "'");
            return v;
        }

        private double expr() {
            double v = term();
            for (;;) {
                if (eat('+')) v += term();
                else if (eat('-')) v -= term();
                else return v;
            }
        }

        private double term() {
            double v = factor();
            for (;;) {
                if (eat('*')) v *= factor();
                else if (eat('/')) v /= factor();
                else if (eat('%')) v %= factor();
                else return v;
            }
        }

        private double factor() {
            if (eat('+')) return factor();
            if (eat('-')) return -factor();
            double v;
            int start = pos;
            if (eat('(')) {
                v = expr();
                if (!eat(')')) throw new RuntimeException("قوس ناقص");
            } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') next();
                v = Double.parseDouble(s.substring(start, pos));
            } else if (ch >= 'a' && ch <= 'z') {
                while (ch >= 'a' && ch <= 'z') next();
                String f = s.substring(start, pos);
                if (f.equals("pi")) v = Math.PI;
                else if (f.equals("e")) v = Math.E;
                else {
                    double x = factor();
                    switch (f) {
                        case "sqrt": v = Math.sqrt(x); break;
                        case "sin": v = Math.sin(x); break;
                        case "cos": v = Math.cos(x); break;
                        case "tan": v = Math.tan(x); break;
                        case "log": v = Math.log10(x); break;
                        case "ln": v = Math.log(x); break;
                        case "abs": v = Math.abs(x); break;
                        default: throw new RuntimeException("دالة مجهولة " + f);
                    }
                }
            } else {
                throw new RuntimeException("حرف غير متوقع");
            }
            if (eat('^')) v = Math.pow(v, factor());
            return v;
        }
    }

    // ---------- json ----------
    private static void json(Builtins.Out o, File cwd, List<String> a) throws IOException {
        if (a.size() < 2) {
            o.print("الاستخدام: json <ملف.json>   (تنسيق وتجميل)\n");
            return;
        }
        File f = Builtins.resolve(cwd, a.get(1));
        if (!f.isFile() || f.length() > 2_000_000) {
            o.print("ملف غير موجود أو كبير جدًا\n");
            return;
        }
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0, r;
            while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
        }
        String s = new String(b, StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder();
        int ind = 0;
        boolean str = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (str) {
                sb.append(c);
                if (c == '\\' && i + 1 < s.length()) sb.append(s.charAt(++i));
                else if (c == '"') str = false;
                continue;
            }
            if (Character.isWhitespace(c)) continue;
            if (c == '"') { str = true; sb.append(c); }
            else if (c == '{' || c == '[') { sb.append(c).append('\n').append(pad(++ind)); }
            else if (c == '}' || c == ']') { sb.append('\n').append(pad(--ind)).append(c); }
            else if (c == ',') { sb.append(",\n").append(pad(ind)); }
            else if (c == ':') { sb.append(": "); }
            else sb.append(c);
        }
        if (ind != 0 || str) o.print("تحذير: JSON غير متوازن\n");
        o.print(sb + "\n");
    }

    private static String pad(int n) {
        StringBuilder p = new StringBuilder();
        for (int i = 0; i < Math.max(0, n); i++) p.append("  ");
        return p.toString();
    }

    // ---------- alias ----------
    private static Map<String, String> aliases;

    private static synchronized Map<String, String> aliases(Context c) {
        if (aliases == null) {
            aliases = new LinkedHashMap<>();
            String raw = prefs(c).getString("aliases", "");
            for (String l : raw.split("\u0001")) {
                int i = l.indexOf('\u0002');
                if (i > 0) aliases.put(l.substring(0, i), l.substring(i + 1));
            }
        }
        return aliases;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("arabterm", Context.MODE_PRIVATE);
    }

    private static synchronized void saveAliases(Context c) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : aliases(c).entrySet()) {
            if (sb.length() > 0) sb.append('\u0001');
            sb.append(e.getKey()).append('\u0002').append(e.getValue());
        }
        prefs(c).edit().putString("aliases", sb.toString()).apply();
    }

    /** يوسّع الكلمة الأولى لو كانت اختصارًا؛ يُستدعى لأوامر الـ shell فقط */
    static String expand(Context c, String line) {
        int sp = line.indexOf(' ');
        String first = sp < 0 ? line : line.substring(0, sp);
        String v = aliases(c).get(first);
        return v == null ? line : v + (sp < 0 ? "" : line.substring(sp));
    }

    private static void alias(Context c, Builtins.Out o, List<String> a) {
        Map<String, String> m = aliases(c);
        if (a.size() == 1) {
            if (m.isEmpty()) o.print("لا توجد اختصارات. مثال: alias ll='ls -la'\n");
            for (Map.Entry<String, String> e : m.entrySet()) o.print("alias " + e.getKey() + "='" + e.getValue() + "'\n");
            return;
        }
        String joined = String.join(" ", a.subList(1, a.size()));
        int eq = joined.indexOf('=');
        if (eq < 1) {
            o.print("الاستخدام: alias اسم=\"أمر\"\n");
            return;
        }
        String name = joined.substring(0, eq).trim();
        String val = joined.substring(eq + 1).trim();
        if (name.contains(" ") || val.isEmpty()) {
            o.print("اسم أو أمر غير صالح\n");
            return;
        }
        m.put(name, val);
        saveAliases(c);
        o.print("تم: " + name + " → " + val + "\n");
    }

    private static void unalias(Context c, Builtins.Out o, List<String> a) {
        if (a.size() < 2) {
            o.print("الاستخدام: unalias <اسم>\n");
            return;
        }
        o.print(aliases(c).remove(a.get(1)) != null ? "تم الحذف\n" : "غير موجود\n");
        saveAliases(c);
    }

    // ---------- apkzip: تجهيز مشروع أندرويد لموقع تحويل zip → apk ----------
    private static void apkzip(Builtins.Out o, File cwd, List<String> a) throws IOException {
        File proj = a.size() > 1 ? Builtins.resolve(cwd, a.get(1)) : cwd;
        if (!proj.isDirectory()) {
            o.print("الاستخدام: apkzip [مجلد المشروع] [out.zip]\n");
            return;
        }
        if (!new File(proj, "settings.gradle").exists() && !new File(proj, "settings.gradle.kts").exists())
            o.print("تنبيه: لا يوجد settings.gradle — هل هذا مجلد مشروع أندرويد؟\n");
        String nm = proj.getCanonicalFile().getName();
        File out = a.size() > 2 ? Builtins.resolve(cwd, a.get(2)) : new File(cwd, nm + ".zip");
        int[] n = {0};
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            addProject(z, proj, nm, n, out);
        }
        o.print("تم إنشاء " + out.getAbsolutePath() + " (" + n[0] + " ملف)\n"
                + "ارفعه على موقع التحويل (zip2apk.html) ليصير APK.\n");
    }

    private static void addProject(ZipOutputStream z, File f, String name, int[] n, File skip) throws IOException {
        String b = f.getName();
        if (f.equals(skip) || b.equals("build") || b.equals(".gradle") || b.equals(".idea") || b.equals(".git")
                || b.equals("local.properties") || b.endsWith(".zip") || b.endsWith(".apk")) return;
        if (f.isDirectory()) {
            File[] c = f.listFiles();
            if (c != null) for (File x : c) addProject(z, x, name + "/" + x.getName(), n, skip);
            return;
        }
        z.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) z.write(buf, 0, r);
        }
        z.closeEntry();
        n[0]++;
    }
}
