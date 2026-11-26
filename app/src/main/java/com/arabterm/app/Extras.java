package com.arabterm.app;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** قسم Claude: أوامر zip و tree + إكمال TAB للملفات */
final class Extras {
    private Extras() {}

    /** العملية الفرعية الجارية (run / lang)، ليستطيع Ctrl+C إيقافها */
    static volatile Process child;

    static void killChild() {
        Process p = child;
        if (p != null) p.destroy();
    }

    // ---------- zip ----------
    static void zip(Builtins.Out o, File cwd, List<String> a) {
        if (a.size() < 3) {
            o.print("الاستخدام: zip <ملف.zip> <ملفات أو مجلدات...>\n");
            return;
        }
        File out = Builtins.resolve(cwd, a.get(1));
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            int[] n = {0};
            for (int i = 2; i < a.size(); i++) {
                File f = Builtins.resolve(cwd, a.get(i));
                if (!f.exists()) {
                    o.print("غير موجود: " + a.get(i) + "\n");
                    continue;
                }
                add(z, f, f.getName(), n, out);
            }
            o.print("تم إنشاء " + out.getName() + " (" + n[0] + " ملف)\n");
        } catch (IOException e) {
            o.print("فشل: " + e.getMessage() + "\n");
        }
    }

    private static void add(ZipOutputStream z, File f, String name, int[] n, File skip) throws IOException {
        if (f.equals(skip)) return;
        if (f.isDirectory()) {
            File[] c = f.listFiles();
            if (c != null) for (File x : c) add(z, x, name + "/" + x.getName(), n, skip);
            return;
        }
        z.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) z.write(b, 0, r);
        }
        z.closeEntry();
        n[0]++;
    }

    // ---------- tree ----------
    static void tree(Builtins.Out o, File cwd, List<String> a) {
        File root = a.size() > 1 ? Builtins.resolve(cwd, a.get(1)) : cwd;
        if (!root.isDirectory()) {
            o.print("خطأ: ليس مجلدًا\n");
            return;
        }
        StringBuilder sb = new StringBuilder(root.getName() + "\n");
        walk(root, "", 0, sb);
        o.print(sb.toString());
    }

    private static void walk(File d, String pre, int depth, StringBuilder sb) {
        File[] c = d.listFiles();
        if (c == null || depth > 6 || sb.length() > 20000) return;
        Arrays.sort(c);
        for (int i = 0; i < c.length; i++) {
            boolean last = i == c.length - 1;
            sb.append(pre).append(last ? "└── " : "├── ").append(c[i].getName())
                    .append(c[i].isDirectory() ? "/" : "").append("\n");
            if (c[i].isDirectory()) walk(c[i], pre + (last ? "    " : "│   "), depth + 1, sb);
        }
    }

    // ---------- إكمال TAB ----------
    /** يرجع {السطر الجديد, قائمة الاحتمالات} أو null لو مفيش تطابق */
    static String[] complete(File cwd, String line) {
        int sp = Math.max(line.lastIndexOf(' '), line.lastIndexOf('\t'));
        String head = line.substring(0, sp + 1);
        String tok = line.substring(sp + 1);
        int sl = tok.lastIndexOf('/');
        String dirPart = sl >= 0 ? tok.substring(0, sl + 1) : "";
        String prefix = sl >= 0 ? tok.substring(sl + 1) : tok;
        File dir = dirPart.isEmpty() ? cwd : Builtins.resolve(cwd, dirPart);
        String[] names = dir.list();
        if (names == null) return null;
        List<String> m = new ArrayList<>();
        for (String n : names) if (n.startsWith(prefix)) m.add(n);
        if (m.isEmpty()) return null;
        java.util.Collections.sort(m);
        String common = m.get(0);
        for (String n : m) {
            int k = 0;
            while (k < common.length() && k < n.length() && common.charAt(k) == n.charAt(k)) k++;
            common = common.substring(0, k);
        }
        String res = common;
        if (m.size() == 1 && new File(dir, common).isDirectory()) res += "/";
        String list = "";
        if (m.size() > 1) list = String.join("  ", m);
        return new String[]{head + dirPart + res, list};
    }
}
