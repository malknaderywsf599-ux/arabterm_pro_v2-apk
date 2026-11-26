package com.arabterm.app;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** أوامر مدمجة: git clone (من GitHub) و wget و curl و unzip */
final class Builtins {

    interface Out {
        void print(String s);
    }

    static volatile boolean cancelled = false;

    private static final Pattern GH = Pattern.compile(
            "^(?:https?://)?(?:www\\.)?(?:github\\.com[/:])?([A-Za-z0-9-]+)/([A-Za-z0-9_.-]+?)(?:\\.git)?/?$");

    private Builtins() {}

    static File resolve(File cwd, String name) {
        File f = new File(name);
        return f.isAbsolute() ? f : new File(cwd, name);
    }

    // ---------- تنزيل ----------
    static long fetch(String url, File dest, Out o) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "ArabTerm/1.0");
            int code = c.getResponseCode();
            if (code >= 400) throw new IOException("رد الخادم: HTTP " + code);
            long total = c.getContentLengthLong();
            long done = 0;
            long mark = 2L << 20;
            try (InputStream in = new BufferedInputStream(c.getInputStream());
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (cancelled) throw new IOException("تم الإلغاء");
                    out.write(buf, 0, n);
                    done += n;
                    if (done >= mark) {
                        o.print("  " + (done >> 20) + " MB" + (total > 0 ? " / " + (total >> 20) + " MB" : "") + "\n");
                        mark += 2L << 20;
                    }
                }
            }
            return done;
        } finally {
            c.disconnect();
        }
    }

    private static String nameFromUrl(String url) {
        try {
            String p = new URL(url).getPath();
            int i = p.lastIndexOf('/');
            String n = i >= 0 ? p.substring(i + 1) : p;
            return n.isEmpty() ? "index.html" : n;
        } catch (Exception e) {
            return "index.html";
        }
    }

    /** wget / curl */
    static void download(Out o, File cwd, List<String> a) {
        cancelled = false;
        boolean curl = a.get(0).equals("curl");
        String url = null, outName = null;
        boolean remoteName = false;
        for (int i = 1; i < a.size(); i++) {
            String x = a.get(i);
            if (x.equals("-O") && curl) remoteName = true;
            else if ((x.equals("-O") || x.equals("-o")) && i + 1 < a.size()) outName = a.get(++i);
            else if (x.startsWith("-")) { /* تجاهل باقي الخيارات */ }
            else if (url == null) url = x;
        }
        if (url == null) {
            o.print("الاستخدام: " + a.get(0) + " <رابط> " + (curl ? "[-o ملف]" : "[-O ملف]") + "\n");
            return;
        }
        if (!url.matches("(?i)^https?://.*")) url = "https://" + url;
        try {
            if (curl && outName == null && !remoteName) {
                File tmp = new File(cwd, ".arabterm_" + System.nanoTime() + ".tmp");
                try {
                    fetch(url, tmp, o);
                    byte[] data = new byte[65536];
                    int n;
                    try (FileInputStream in = new FileInputStream(tmp)) {
                        n = in.read(data);
                    }
                    o.print(new String(data, 0, Math.max(n, 0), "UTF-8") + "\n");
                } finally {
                    tmp.delete();
                }
                return;
            }
            File dest = resolve(cwd, outName != null ? outName : nameFromUrl(url));
            o.print("جارٍ التنزيل: " + url + "\n");
            long size = fetch(url, dest, o);
            o.print("تم الحفظ: " + dest.getName() + " (" + (size / 1024) + " KB)\n");
        } catch (Exception e) {
            o.print("فشل: " + e.getMessage() + "\n");
        }
    }

    // ---------- فك الضغط ----------
    static int extract(File zip, File dest, boolean stripTop) throws IOException {
        dest.mkdirs();
        String root = dest.getCanonicalPath() + File.separator;
        int count = 0;
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry e;
            byte[] buf = new byte[16384];
            while ((e = zis.getNextEntry()) != null) {
                if (cancelled) throw new IOException("تم الإلغاء");
                String name = e.getName().replace('\\', '/');
                if (stripTop) {
                    int i = name.indexOf('/');
                    if (i < 0) continue;
                    name = name.substring(i + 1);
                }
                if (name.isEmpty()) continue;
                File f = new File(dest, name);
                if (!f.getCanonicalPath().startsWith(root)) continue; // حماية Zip Slip
                if (e.isDirectory() || name.endsWith("/")) {
                    f.mkdirs();
                    continue;
                }
                File parent = f.getParentFile();
                if (parent != null) parent.mkdirs();
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                }
                count++;
            }
        }
        return count;
    }

    static void unzip(Out o, File cwd, List<String> a) {
        cancelled = false;
        String file = null, dir = null;
        for (int i = 1; i < a.size(); i++) {
            String x = a.get(i);
            if (x.equals("-d") && i + 1 < a.size()) dir = a.get(++i);
            else if (x.startsWith("-")) { /* تجاهل */ }
            else if (file == null) file = x;
        }
        if (file == null) {
            o.print("الاستخدام: unzip <ملف.zip> [-d مجلد]\n");
            return;
        }
        File zip = resolve(cwd, file);
        if (!zip.isFile()) {
            o.print("خطأ: الملف غير موجود: " + file + "\n");
            return;
        }
        try {
            File dest = dir != null ? resolve(cwd, dir) : cwd;
            int n = extract(zip, dest, false);
            o.print("تم فك الضغط: " + n + " ملف\n");
        } catch (Exception e) {
            o.print("فشل: " + e.getMessage() + "\n");
        }
    }

    // ---------- git clone ----------
    static void gitClone(Out o, File cwd, List<String> a) {
        cancelled = false;
        String url = null, dir = null, branch = null;
        for (int i = 2; i < a.size(); i++) {
            String x = a.get(i);
            if (x.equals("-b") || x.equals("--branch")) {
                if (i + 1 < a.size()) branch = a.get(++i);
            } else if (x.equals("--depth")) {
                i++;
            } else if (x.startsWith("-")) {
                // تجاهل
            } else if (url == null) {
                url = x;
            } else if (dir == null) {
                dir = x;
            }
        }
        if (url == null) {
            o.print("الاستخدام: git clone <رابط GitHub> [مجلد] [-b فرع]\n");
            return;
        }
        Matcher m = GH.matcher(url);
        if (!m.matches()) {
            o.print("خطأ: المدعوم فقط روابط GitHub، مثال:\n  git clone https://github.com/user/repo\n");
            return;
        }
        String user = m.group(1), repo = m.group(2);
        File dest = resolve(cwd, dir != null ? dir : repo);
        String[] existing = dest.list();
        if (dest.exists() && existing != null && existing.length > 0) {
            o.print("خطأ: المجلد موجود وليس فارغًا: " + dest.getName() + "\n");
            return;
        }
        File tmp = new File(cwd, ".arabterm_" + System.nanoTime() + ".zip");
        try {
            o.print("جارٍ تنزيل " + user + "/" + repo + " ...\n");
            String base = "https://codeload.github.com/" + user + "/" + repo + "/zip/";
            String[] refs = branch == null
                    ? new String[]{"HEAD"}
                    : new String[]{"refs/heads/" + branch, "refs/tags/" + branch};
            IOException last = null;
            boolean ok = false;
            for (String ref : refs) {
                try {
                    fetch(base + ref, tmp, o);
                    ok = true;
                    break;
                } catch (IOException e) {
                    last = e;
                }
            }
            if (!ok) throw last;
            int n = extract(tmp, dest, true);
            o.print("تم! استُخرج " + n + " ملف إلى: " + dest.getName() + "\n"
                    + "(ملاحظة: هذه نسخة من الملفات بدون سجل git)\n");
        } catch (Exception e) {
            o.print("فشل: " + e.getMessage() + "\n");
        } finally {
            tmp.delete();
        }
    }
}
