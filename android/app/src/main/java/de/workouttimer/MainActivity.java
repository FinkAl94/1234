package de.workouttimer;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** Hülle für die Web-App: WebView + Brücke für Vibration, Sprache, Bildschirm-an und Dateien. */
public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1, REQ_SAVE = 2, REQ_BK_NEW = 3, REQ_BK_OPEN = 4;
    private static final int RW = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final AtomicReference<String> toWrite = new AtomicReference<>();
    private volatile Uri candidate;
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingSave;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#1a0d2e"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try { startActivityForResult(i, REQ_OPEN); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        setContentView(web);

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.GERMAN);
                ttsReady = true;
            }
        });

        if (state != null) web.restoreState(state);
        else web.loadUrl("file:///android_asset/www/index.html");
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("(window.appBack && window.appBack()) ? 'yes' : 'no'", v -> {
            if (v == null || !v.contains("yes")) MainActivity.super.onBackPressed();
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OPEN && fileCallback != null) {
            Uri[] r = (res == RESULT_OK && data != null && data.getData() != null) ? new Uri[]{data.getData()} : null;
            fileCallback.onReceiveValue(r);
            fileCallback = null;
        } else if ((req == REQ_BK_NEW || req == REQ_BK_OPEN) && res == RESULT_OK && data != null && data.getData() != null) {
            backupPicked(data.getData(), req == REQ_BK_NEW);
        } else if (req == REQ_SAVE) {
            boolean ok = false;
            if (res == RESULT_OK && data != null && data.getData() != null && pendingSave != null) {
                try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                    os.write(pendingSave.getBytes(StandardCharsets.UTF_8));
                    ok = true;
                } catch (Exception ignored) {}
            }
            pendingSave = null;
            if (res == RESULT_OK) web.evaluateJavascript("toast('" + (ok ? "Sicherung gespeichert" : "Speichern fehlgeschlagen") + "')", null);
        }
    }

    /* ---- Automatische Sicherung in eine selbst gewählte Datei ---- */

    private SharedPreferences prefs() { return getSharedPreferences("sicherung", MODE_PRIVATE); }

    private void tell(String kind, String... args) {
        StringBuilder js = new StringBuilder("window.onBackup && onBackup(" + JSONObject.quote(kind));
        for (String a : args) js.append(",").append(JSONObject.quote(a));
        runOnUiThread(() -> { if (!isDestroyed()) web.evaluateJavascript(js.append(")").toString(), null); });
    }

    /** Dauerhaften Zugriff sichern. Eine neue Datei wird sofort verknüpft, eine vorhandene erst, wenn die App ihren Inhalt geprüft hat. */
    private void backupPicked(Uri uri, boolean isNew) {
        io.execute(() -> {
            try {
                getContentResolver().takePersistableUriPermission(uri, RW);
            } catch (SecurityException e) { tell("denied"); return; }
            if (isNew) { link(uri); tell("linked", nameOf(uri)); return; }
            try {
                byte[] b = readAll(uri);
                candidate = uri;
                tell("opened", nameOf(uri), new String(b, StandardCharsets.UTF_8));
            } catch (Exception e) { tell("denied"); }
        });
    }

    private void link(Uri uri) {
        String old = prefs().getString("uri", null);
        prefs().edit().putString("uri", uri.toString()).commit();
        if (old != null && !old.equals(uri.toString())) release(old);
    }

    private void release(String uri) {
        try { getContentResolver().releasePersistableUriPermission(Uri.parse(uri), RW); } catch (Exception ignored) {}
    }

    private String nameOf(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) {}
        return "Sicherung";
    }

    private byte[] readAll(Uri uri) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("nicht lesbar");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    /** Schreibt den neuesten Stand und liest ihn zur Kontrolle zurück. */
    private void writeBackup() {
        String content = toWrite.getAndSet(null);
        if (content == null) return;
        try {
            Uri uri = Uri.parse(prefs().getString("uri", ""));
            byte[] b = content.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                if (os == null) throw new IOException("nicht schreibbar");
                os.write(b);
            }
            tell(Arrays.equals(b, readAll(uri)) ? "ok" : "fail");
        } catch (Exception e) { tell("fail"); }
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        if (tts != null) tts.shutdown();
        web.destroy();
        super.onDestroy();
    }

    private class Bridge {
        @JavascriptInterface
        public void keepAwake(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        /** Muster wie bei navigator.vibrate, z. B. "300" oder "150,100,150". */
        @JavascriptInterface
        public void vibrate(String pattern) {
            try {
                String[] parts = pattern.split(",");
                long[] t = new long[parts.length + 1];
                for (int i = 0; i < parts.length; i++) t[i + 1] = Long.parseLong(parts[i].trim());
                Vibrator vb = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (vb == null || !vb.hasVibrator()) return;
                if (Build.VERSION.SDK_INT >= 26) vb.vibrate(VibrationEffect.createWaveform(t, -1));
                else vb.vibrate(t, -1);
            } catch (Exception ignored) {}
        }

        /** Lautes Signal über den Alarm-Kanal: "start" = drei steigende Töne, "end" = lange Tonfolge. */
        @JavascriptInterface
        public void loudSignal(String kind) {
            Handler h = new Handler(Looper.getMainLooper());
            h.post(() -> {
                try {
                    ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME);
                    long total;
                    if ("end".equals(kind)) {
                        int[] seq = {0, 400, 800, 1200};
                        for (int t : seq) h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 300), t);
                        h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 1400), 1600);
                        total = 3200;
                    } else {
                        h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200), 0);
                        h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200), 300);
                        h.postDelayed(() -> tg.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 900), 600);
                        total = 1700;
                    }
                    h.postDelayed(tg::release, total);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void speak(String text) {
            if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "wt");
        }

        @JavascriptInterface
        public void stopSpeak() {
            if (ttsReady) tts.stop();
        }

        @JavascriptInterface
        public void backupCreate(String name) {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, name);
            pick(i, REQ_BK_NEW);
        }

        @JavascriptInterface
        public void backupOpen() {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*");
            pick(i, REQ_BK_OPEN);
        }

        private void pick(Intent i, int req) {
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            runOnUiThread(() -> { try { startActivityForResult(i, req); } catch (Exception e) { tell("denied"); } });
        }

        @JavascriptInterface
        public void backupAccept() {
            Uri u = candidate;
            candidate = null;
            if (u != null) link(u);
        }

        @JavascriptInterface
        public void backupWrite(String content) {
            toWrite.set(content);
            io.execute(MainActivity.this::writeBackup);
        }

        @JavascriptInterface
        public void backupOff() {
            io.execute(() -> {
                String old = prefs().getString("uri", null);
                prefs().edit().clear().commit();
                if (old != null) release(old);
            });
        }

        @JavascriptInterface
        public void saveFile(String name, String content) {
            runOnUiThread(() -> {
                pendingSave = content;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { pendingSave = null; }
            });
        }
    }
}
