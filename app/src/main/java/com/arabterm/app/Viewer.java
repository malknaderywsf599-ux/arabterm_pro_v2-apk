package com.arabterm.app;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;

/** قسم Claude: عرض أجزاء الملفات بأرقام الأسطر: view <ملف> [من] [إلى] */
final class Viewer {
    private Viewer() {}

    static void view(Builtins.Out o, File cwd, List<String> a) {
        if (a.size() < 2) {
            o.print("الاستخدام: view <ملف> [من] [إلى]   (الافتراضي: الأسطر 1 إلى 80)\n");
            return;
        }
        File f = Builtins.resolve(cwd, a.get(1));
        if (!f.isFile()) {
            o.print("خطأ: الملف غير موجود: " + a.get(1) + "\n");
            return;
        }
        int from = 1, to = 80;
        try {
            if (a.size() > 2) {
                from = Math.max(1, Integer.parseInt(a.get(2)));
                to = from + 79;
            }
            if (a.size() > 3) to = Integer.parseInt(a.get(3));
        } catch (NumberFormatException e) {
            o.print("خطأ: الأرقام غير صحيحة\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        boolean more = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) {
                n++;
                if (n < from) continue;
                if (n > to) {
                    more = true;
                    break;
                }
                sb.append(String.format("%4d  ", n)).append(line).append("\n");
            }
        } catch (IOException e) {
            o.print("فشل: " + e.getMessage() + "\n");
            return;
        }
        if (sb.length() == 0) sb.append("(لا توجد أسطر في هذا النطاق)\n");
        if (more) sb.append("— التالي: view ").append(a.get(1)).append(' ').append(to + 1).append("\n");
        o.print(sb.toString());
    }
}
