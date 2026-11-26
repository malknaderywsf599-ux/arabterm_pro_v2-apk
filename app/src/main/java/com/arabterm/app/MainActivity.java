package com.arabterm.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007");
    private static final Pattern CD = Pattern.compile("(^|[;&|(\\s])(cd|pushd|popd)(\\s|$|;)");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ExecutorService worker = Executors.newCachedThreadPool();

    private TextView out, promptView;
    private ScrollView scroll;
    private EditText input;

    private volatile Process shell;
    private volatile OutputStream shellIn;
    private File home;
    private volatile File cwd;

    private final List<String> history = new ArrayList<>();
    private int histPos = 0;
    private float textSize = 13f;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        out = findViewById(R.id.output);
        promptView = findViewById(R.id.prompt);
        scroll = findViewById(R.id.scroll);
        input = findViewById(R.id.input);

        out.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> GeminiPart.smoothScrollToBottom(scroll));

        home = new File(getFilesDir(), "home");
        home.mkdirs();
        TermuxProEngine.initTermuxEnvironment(getFilesDir(), home);
        cwd = home;
        try {
            File s = new File(home, "storage");
            if (!s.exists()) {
                Os.symlink(Environment.getExternalStorageDirectory().getAbsolutePath(), s.getAbsolutePath());
            }
        } catch (Exception ignored) { }

        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        }

        loadHistory();
        buildKeys();
        input.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_NULL
                    || (ev != null && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                submit();
                return true;
            }
            return false;
        });
        findViewById(R.id.send).setOnClickListener(v -> submit());
        GeminiPart.attachTermuxExperience(this, scroll, out, promptView, input, findViewById(R.id.prompt_line));

        print(getString(R.string.welcome));
        updatePrompt();
        startShell();
    }

    // ---------- الواجهة ----------
    private void buildKeys() {
        LinearLayout keys = findViewById(R.id.keys);
        addKey(keys, "TAB", this::tabComplete);
        addKey(keys, "Ctrl+C", this::interrupt);
        addKey(keys, "↑", () -> historyMove(-1));
        addKey(keys, "↓", () -> historyMove(1));
        addKey(keys, "/", () -> insert("/"));
        addKey(keys, "-", () -> insert("-"));
        addKey(keys, "|", () -> insert("|"));
        addKey(keys, "~", () -> insert("~"));
        addKey(keys, "A+", () -> setSize(textSize + 1));
        addKey(keys, "A-", () -> setSize(textSize - 1));
    }

    private void addKey(LinearLayout parent, String label, final Runnable r) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setAllCaps(false);
        bt.setMinWidth(0);
        bt.setMinimumWidth(0);
        bt.setTextColor(getResources().getColor(R.color.fg));
        bt.setBackgroundColor(getResources().getColor(R.color.key_bg));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(3, 2, 3, 2);
        bt.setLayoutParams(lp);
        bt.setOnClickListener(v -> r.run());
        parent.addView(bt);
    }

    private void loadHistory() {
        String h = getSharedPreferences("arabterm", MODE_PRIVATE).getString("history", "");
        if (!h.isEmpty()) for (String x : h.split("\u0001")) if (!x.isEmpty()) history.add(x);
        histPos = history.size();
    }

    private void saveHistory() {
        while (history.size() > 200) history.remove(0);
        getSharedPreferences("arabterm", MODE_PRIVATE).edit()
                .putString("history", String.join("\u0001", history)).apply();
    }

    private void tabComplete() {
        String line = input.getText().toString();
        String[] r = Extras.complete(cwd, line);
        if (r == null) {
            insert("\t");
            return;
        }
        input.setText(r[0]);
        input.setSelection(r[0].length());
        if (!r[1].isEmpty()) print(r[1] + "\n");
    }

    private void insert(String s) {
        int pos = Math.max(0, input.getSelectionStart());
        input.getText().insert(pos, s);
    }

    private void setSize(float s) {
        textSize = Math.max(8f, Math.min(28f, s));
        out.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        promptView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
    }

    private void historyMove(int d) {
        if (history.isEmpty()) return;
        histPos = Math.max(0, Math.min(history.size(), histPos + d));
        input.setText(histPos == history.size() ? "" : history.get(histPos));
        input.setSelection(input.getText().length());
    }

    private String promptText() {
        String p = cwd.getAbsolutePath();
        String h = home.getAbsolutePath();
        if (p.equals(h)) p = "~";
        else if (p.startsWith(h + "/")) p = "~" + p.substring(h.length());
        return p + " $ ";
    }

    private void updatePrompt() {
        ui.post(() -> promptView.setText(promptText()));
    }

    /** آمن للاستدعاء من أي Thread */
    private void print(final String s) {
        ui.post(() -> {
            out.append(ANSI.matcher(s).replaceAll(""));
            if (out.length() > 300000) {
                CharSequence t = out.getText();
                out.setText(t.subSequence(t.length() - 150000, t.length()));
            }
        });
    }

    // ---------- الأوامر ----------
    private void submit() {
        String line = input.getText().toString();
        input.setText("");
        handle(line);
    }

    private void handle(String line) {
        String t = line.trim();
        print(promptText() + line + "\n");
        if (t.isEmpty()) return;
        history.add(t);
        histPos = history.size();
        saveHistory();

        final List<String> a = tokenize(t);
        if (a.isEmpty()) return;
        final File dir = cwd;
        final Builtins.Out o = this::print;

        switch (a.get(0)) {
            case "clear":
            case "cls":
                out.setText("");
                return;
            case "help":
            case "مساعدة":
                print(getString(R.string.help_text));
                return;
            case "exit":
                finish();
                return;
            case "git":
                if (a.size() > 1 && a.get(1).equals("clone")) {
                    worker.execute(() -> Builtins.gitClone(o, dir, a));
                } else {
                    print(getString(R.string.git_only_clone) + "\n");
                }
                return;
            case "wget":
            case "curl":
                worker.execute(() -> Builtins.download(o, dir, a));
                return;
            case "view":
                worker.execute(() -> Viewer.view(o, dir, a));
                return;
            case "history":
                for (int i = 0; i < history.size(); i++) print((i + 1) + "  " + history.get(i) + "\n");
                return;
            case "copy":
                worker.execute(() -> Clip.copyFile(this, o, dir, a));
                return;
            case "zip":
                worker.execute(() -> Extras.zip(o, dir, a));
                return;
            case "tree":
                worker.execute(() -> Extras.tree(o, dir, a));
                return;
            case "unzip":
                worker.execute(() -> Builtins.unzip(o, dir, a));
                return;
            case "pkg":
            case "apt":
                worker.execute(() -> GeminiPart.pkg(this, o, getFilesDir(), dir, a));
                return;
            case "doctor":
                worker.execute(() -> GeminiPart.doctor(this, o, getFilesDir(), home));
                return;
            case "theme":
                GeminiPart.theme(this, o, out, promptView, input, scroll, findViewById(R.id.keys), a);
                return;
            case "stats":
                worker.execute(() -> GeminiPart.stats(o, home, dir));
                return;
            case "lang":
                worker.execute(() -> GeminiLangsAndDownloads.langCommand(this, o, getFilesDir(), dir, a));
                return;
            case "run":
                worker.execute(() -> GeminiLangsAndDownloads.runSourceFile(o, getFilesDir(), dir, a.size() > 1 ? a.subList(1, a.size()) : java.util.Collections.emptyList()));
                return;
            case "dl":
                worker.execute(() -> GeminiLangsAndDownloads.downloadHub(o, getFilesDir(), dir, a));
                return;
            default:
                if (TermuxProEngine.handles(a.get(0))) {
                    worker.execute(() -> TermuxProEngine.run(this, o, getFilesDir(), home, dir, a));
                    return;
                }
                if (ClaudePro.handles(a.get(0))) {
                    worker.execute(() -> ClaudePro.run(this, o, dir, a));
                    return;
                }
                if (!ClaudePro.expand(this, t).equals(t)) {
                    sendToShell(ClaudePro.expand(this, t));
                    return;
                }
                sendToShell(t);
        }
    }

    private static List<String> tokenize(String s) {
        List<String> r = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        char q = 0;
        boolean has = false;
        for (char c : s.toCharArray()) {
            if (q != 0) {
                if (c == q) q = 0;
                else b.append(c);
            } else if (c == '"' || c == '\'') {
                q = c;
                has = true;
            } else if (Character.isWhitespace(c)) {
                if (b.length() > 0 || has) {
                    r.add(b.toString());
                    b.setLength(0);
                    has = false;
                }
            } else {
                b.append(c);
            }
        }
        if (b.length() > 0 || has) r.add(b.toString());
        return r;
    }

    // ---------- الـ shell ----------
    private void startShell() {
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh");
            pb.directory(cwd);
            pb.redirectErrorStream(true);
            Map<String, String> env = pb.environment();
            String sysPath = env.containsKey("PATH") ? env.get("PATH") : "/system/bin:/system/xbin";
            File bin = new File(getFilesDir(), "usr/bin");
            bin.mkdirs();
            env.put("HOME", home.getAbsolutePath());
            env.put("PREFIX", new File(getFilesDir(), "usr").getAbsolutePath());
            env.put("LD_LIBRARY_PATH", new File(getFilesDir(), "usr/lib").getAbsolutePath());
            env.put("TMPDIR", getCacheDir().getAbsolutePath());
            env.put("PATH", bin.getAbsolutePath() + ":" + sysPath);
            env.put("TERM", "dumb");
            env.put("LANG", "en_US.UTF-8");
            final Process p = pb.start();
            shell = p;
            shellIn = p.getOutputStream();
            new Thread(() -> readLoop(p), "shell-reader").start();
        } catch (IOException e) {
            print("خطأ: " + e.getMessage() + "\n");
        }
    }

    private void readLoop(Process p) {
        StringBuilder pend = new StringBuilder();
        try (Reader r = new InputStreamReader(p.getInputStream(), "UTF-8")) {
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) != -1) {
                if (p != shell) return;
                String s = pend.toString() + new String(buf, 0, n);
                pend.setLength(0);
                StringBuilder emit = new StringBuilder();
                while (true) {
                    int i = s.indexOf('\u0001');
                    if (i < 0) {
                        emit.append(s);
                        break;
                    }
                    emit.append(s, 0, i);
                    int nl = s.indexOf('\n', i);
                    if (nl < 0) {
                        pend.append(s.substring(i));
                        break;
                    }
                    String m = s.substring(i + 1, nl);
                    if (m.startsWith("CWD:")) {
                        File f = new File(m.substring(4).trim());
                        if (f.isDirectory()) {
                            cwd = f;
                            updatePrompt();
                        }
                    }
                    s = s.substring(nl + 1);
                }
                if (emit.length() > 0) print(emit.toString());
            }
        } catch (IOException ignored) { }
        if (p == shell) print("\n" + getString(R.string.session_ended) + "\n");
    }

    private void sendToShell(String cmd) {
        if (shell == null || shellIn == null) startShell();
        final String payload = cmd + "\n"
                + (CD.matcher(cmd).find() ? "printf '\\001CWD:%s\\n' \"$PWD\"\n" : "");
        final OutputStream os = shellIn;
        writer.execute(() -> {
            try {
                os.write(payload.getBytes("UTF-8"));
                os.flush();
            } catch (IOException e) {
                print(getString(R.string.session_restart) + "\n");
                ui.post(this::startShell);
            }
        });
    }

    private void interrupt() {
        print("^C\n");
        Builtins.cancelled = true;
        Extras.killChild();
        Process p = shell;
        shell = null;
        if (p != null) p.destroy();
        startShell();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Process p = shell;
        shell = null;
        if (p != null) p.destroy();
        writer.shutdownNow();
        worker.shutdownNow();
    }
}
