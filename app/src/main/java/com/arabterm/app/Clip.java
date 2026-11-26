package com.arabterm.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;

/** قسم Claude: copy <ملف> — ينسخ محتوى الملف كله إلى الحافظة */
final class Clip {
    private static final int MAX = 500 * 1024;

    private Clip() {}

    static void copyFile(final Activity act, Builtins.Out o, File cwd, List<String> a) {
        if (a.size() < 2) {
            o.print("الاستخدام: copy <ملف>   (ينسخ المحتوى إلى الحافظة)\n");
            return;
        }
        File f = Builtins.resolve(cwd, a.get(1));
        if (!f.isFile()) {
            o.print("خطأ: الملف غير موجود: " + a.get(1) + "\n");
            return;
        }
        if (f.length() > MAX) {
            o.print("الملف كبير (أكثر من 500 KB). استخدم: view " + a.get(1) + " لنسخه على أجزاء.\n");
            return;
        }
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            final String text = bo.toString("UTF-8");
            final String name = f.getName();
            act.runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(name, text));
            });
            o.print("تم نسخ " + name + " (" + text.length() + " حرف) إلى الحافظة. الصقه في أي مكان.\n");
        } catch (IOException e) {
            o.print("فشل: " + e.getMessage() + "\n");
        }
    }
}
