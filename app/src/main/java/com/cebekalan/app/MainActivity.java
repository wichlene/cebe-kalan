package com.cebekalan.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Collections;

/**
 * Web sayfasını gösteren ince kabuk. Sayfa APK'nın içinden ya da indirilen daha yeni
 * sürümden açılır; ikisi de aynı adresi kullandığı için kayıtlar güncellemede korunur.
 */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ADRES = "https://" + HOST + "/index.html";
    private static final int EN_FAZLA = 5 * 1024 * 1024;

    private SharedPreferences ayar;
    private WebView web;
    private volatile int acik;       // açık olan indirilen sürüm, 0 ise APK'nın içindeki
    private volatile boolean bekleyen, denetleniyor;
    private long sonDenetim = -1;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ayar = getSharedPreferences("guncelleme", MODE_PRIVATE);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.zemin));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.addJavascriptInterface(new Kopru(), "Kabuk");
        web.setWebViewClient(new Istemci());
        yerlestir();
        surumSec();
        web.loadUrl(ADRES);
    }

    private void yerlestir() {
        View ust = new View(this), alt = new View(this);
        ust.setBackgroundColor(getColor(R.color.sari));
        alt.setBackgroundColor(getColor(R.color.zemin));
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL);
        kok.addView(ust, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        kok.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        kok.addView(alt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        setContentView(kok);

        if (Build.VERSION.SDK_INT < 30) {
            getWindow().setStatusBarColor(getColor(R.color.sari));
            kok.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            return;
        }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        boolean gece = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int us = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
        int al = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        WindowInsetsController k = getWindow().getInsetsController();
        if (k != null) k.setSystemBarsAppearance(gece ? us : us | al, us | al);
        kok.setOnApplyWindowInsetsListener((v, i) -> {
            android.graphics.Insets p = i.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            yukseklik(ust, p.top);
            yukseklik(alt, p.bottom);
            kok.setPadding(p.left, 0, p.right, 0);
            return WindowInsets.CONSUMED;
        });
    }

    private static void yukseklik(View v, int h) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p.height != h) {
            p.height = h;
            v.setLayoutParams(p);
        }
    }

    // ---- Sürüm seçimi ----

    private File dosya(int surum) {
        return new File(getFilesDir(), "web-" + surum + ".html");
    }

    private boolean gecerli(int surum) {
        return surum > BuildConfig.VERSION_CODE && dosya(surum).isFile();
    }

    /** Yeni sürüm iki denemede açılamazsa son çalışan sürüme döner. */
    private void surumSec() {
        bekleyen = false;
        int yeni = ayar.getInt("yeni", 0), saglam = ayar.getInt("saglam", 0);
        if (gecerli(yeni) && yeni != saglam) {
            int deneme = ayar.getInt("deneme", 0);
            if (deneme < 2) {
                ayar.edit().putInt("deneme", deneme + 1).commit();
                acik = yeni;
                return;
            }
            ayar.edit().putInt("bozuk", yeni).putInt("yeni", saglam).putInt("deneme", 0).commit();
            dosya(yeni).delete();
        }
        acik = gecerli(saglam) ? saglam : 0;
    }

    private final class Kopru {
        /** Sayfa hatasız açılınca kendisi çağırır. */
        @JavascriptInterface
        public void hazir() {
            int s = acik;
            if (s == 0) return;
            ayar.edit().putInt("saglam", s).putInt("deneme", 0).apply();
            File[] l = getFilesDir().listFiles((d, ad) -> ad.matches("web-\\d+\\.html"));
            if (l != null) for (File f : l) {
                if (!f.equals(dosya(s)) && !f.equals(dosya(ayar.getInt("yeni", 0)))) f.delete();
            }
        }

        @JavascriptInterface
        public String surum() {
            return "1.0." + Math.max(acik, BuildConfig.VERSION_CODE);
        }

        @JavascriptInterface
        public void yenile() {
            runOnUiThread(() -> {
                surumSec();
                web.loadUrl(ADRES);
            });
        }

        @JavascriptInterface
        public void paylas(String metin) {
            runOnUiThread(() -> startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, metin), null)));
        }
    }

    private final class Istemci extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String yol = r.getUrl().getPath();
            if (HOST.equals(r.getUrl().getHost()) && yol != null) {
                try {
                    if (yol.equals("/index.html")) {
                        int s = acik;
                        InputStream g = s > 0 ? new FileInputStream(dosya(s)) : getAssets().open("web/index.html");
                        return cevap(200, "text/html", g);
                    }
                    if (yol.matches("/fonts/[a-z0-9-]+\\.woff2")) {
                        return cevap(200, "font/woff2", getAssets().open("web" + yol));
                    }
                } catch (IOException e) {
                    // aşağıda 404 döner
                }
            }
            return cevap(404, "text/plain", new ByteArrayInputStream(new byte[0]));
        }

        private WebResourceResponse cevap(int kod, String tur, InputStream g) {
            return new WebResourceResponse(tur, "utf-8", kod, kod == 200 ? "OK" : "Not Found",
                    Collections.singletonMap("Cache-Control", "no-store"), g);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return !HOST.equals(r.getUrl().getHost());
        }
    }

    // ---- Güncelleme ----

    @Override
    protected void onStart() {
        super.onStart();
        if (bekleyen) web.evaluateJavascript("window.yeniSurum&&yeniSurum(true)", null);
        long simdi = SystemClock.elapsedRealtime();
        if (BuildConfig.GUNCELLEME.isEmpty() || denetleniyor
                || sonDenetim >= 0 && simdi - sonDenetim < 60_000) return;
        sonDenetim = simdi;
        denetleniyor = true;
        new Thread(() -> {
            try {
                denetle();
            } catch (Exception e) {
                // İnternet yoksa ya da dosya bozuksa eldeki sürümle devam edilir.
            } finally {
                denetleniyor = false;
            }
        }).start();
    }

    private void denetle() throws Exception {
        JSONObject j = new JSONObject(new String(indir("surum.json?t=" + System.currentTimeMillis()), "UTF-8"));
        int surum = j.getInt("surum");
        int eldeki = Math.max(BuildConfig.VERSION_CODE, Math.max(acik, ayar.getInt("yeni", 0)));
        if (surum <= eldeki || surum == ayar.getInt("bozuk", 0)) return;
        if (j.getInt("kabuk") > BuildConfig.KABUK) {
            runOnUiThread(this::apkSor);
            return;
        }
        byte[] veri = indir("web-" + surum + ".html");
        StringBuilder ozet = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(veri)) ozet.append(String.format("%02x", x));
        if (!ozet.toString().equals(j.getString("sha256"))) return;
        File gecici = new File(getFilesDir(), "indirilen.tmp");
        try (FileOutputStream c = new FileOutputStream(gecici)) {
            c.write(veri);
            c.getFD().sync();
        }
        if (!gecici.renameTo(dosya(surum))) return;
        ayar.edit().putInt("yeni", surum).putInt("deneme", 0).commit();
        bekleyen = true;
        runOnUiThread(() -> web.evaluateJavascript("window.yeniSurum&&yeniSurum(false)", null));
    }

    private static byte[] indir(String ad) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BuildConfig.GUNCELLEME + ad).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(20_000);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream g = c.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] t = new byte[16384];
                for (int n; (n = g.read(t)) > 0; ) {
                    o.write(t, 0, n);
                    if (o.size() > EN_FAZLA) throw new IOException("Dosya çok büyük");
                }
                return o.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private void apkSor() {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setMessage("Bu güncelleme için uygulamanın yeniden kurulması gerekiyor. Kayıtların silinmez.")
                .setPositiveButton("İndir", (d, w) ->
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.APK))))
                .setNegativeButton("Sonra", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("!!(window.geriTus&&geriTus())", s -> {
            if (!"true".equals(s)) finish();
        });
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
