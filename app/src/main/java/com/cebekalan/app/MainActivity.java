package com.cebekalan.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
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
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Web sayfasını gösteren ince kabuk. Sayfa APK'nın içinden ya da indirilen daha yeni
 * sürümden açılır; ikisi de aynı adresi kullandığı için kayıtlar güncellemede korunur.
 */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ADRES = "https://" + HOST + "/index.html";
    /** Yalnızca harita görüntüleri dışarıdan yüklenir. */
    private static final Set<String> HARITA = new HashSet<>(Arrays.asList("tiles.openfreemap.org"));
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
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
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
        public void takipBasla() {
            runOnUiThread(MainActivity.this::takipBasla);
        }

        @JavascriptInterface
        public String takipDurum() {
            long id = TakipServis.ayar(MainActivity.this).getLong("id", 0);
            if (id == 0) return "{\"acik\":false}";
            TakipServis s = TakipServis.calisan;
            double km = s != null ? s.km() : TakipServis.uzunluk(TakipServis.dosya(MainActivity.this, id)) / 1000;
            return "{\"acik\":true,\"id\":" + id + ",\"km\":" + km + ",\"nokta\":" + (s == null ? 0 : s.nokta()) + "}";
        }

        @JavascriptInterface
        public String takipBitir() {
            String d = takipDurum();
            TakipServis.ayar(MainActivity.this).edit().putLong("id", 0).commit();
            stopService(new Intent(MainActivity.this, TakipServis.class));
            return d;
        }

        /** Rotanın "zaman,enlem,boylam" satırları. */
        @JavascriptInterface
        public String iz(String id) {
            if (!id.matches("\\d{1,18}")) return "";
            StringBuilder b = new StringBuilder();
            try (InputStreamReader o = new InputStreamReader(new FileInputStream(TakipServis.dosya(MainActivity.this, Long.parseLong(id))), "UTF-8")) {
                char[] t = new char[16384];
                for (int n; (n = o.read(t)) > 0; ) b.append(t, 0, n);
            } catch (IOException e) {
                return "";
            }
            return b.toString();
        }

        /** Listede olmayan rotaları siler. Açık vardiyaya dokunmaz. */
        @JavascriptInterface
        public void izTemizle(String kalacak) {
            Set<String> k = new HashSet<>(Arrays.asList(kalacak.split(",")));
            k.add(String.valueOf(TakipServis.ayar(MainActivity.this).getLong("id", 0)));
            File[] l = TakipServis.klasor(MainActivity.this).listFiles();
            if (l != null) for (File f : l) if (!k.contains(f.getName().replace(".csv", ""))) f.delete();
        }

        @JavascriptInterface
        public void ayarAc(String tur) {
            runOnUiThread(() -> ac("gps".equals(tur)
                    ? new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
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
            if ("https".equals(r.getUrl().getScheme()) && HARITA.contains(r.getUrl().getHost())) return null;
            if ("blob".equals(r.getUrl().getScheme()) || "data".equals(r.getUrl().getScheme())) return null;
            if (HOST.equals(r.getUrl().getHost()) && yol != null) {
                try {
                    if (yol.equals("/index.html")) {
                        int s = acik;
                        InputStream g = s > 0 ? new FileInputStream(dosya(s)) : getAssets().open("web/index.html");
                        return cevap(200, "text/html", g);
                    }
                    if (yol.matches("/lib/[a-z0-9-]+\\.(js|css)")) {
                        return cevap(200, yol.endsWith("js") ? "text/javascript" : "text/css", getAssets().open("web" + yol));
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
            Uri u = r.getUrl();
            if (HOST.equals(u.getHost())) return false;
            if ("https".equals(u.getScheme())) ac(new Intent(Intent.ACTION_VIEW, u));
            return true;
        }
    }

    private void ac(Intent i) {
        try {
            startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            // Açacak uygulama yoksa yapılacak bir şey yok.
        }
    }

    // ---- Vardiya takibi ----

    private boolean konumIzni() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void takipBasla() {
        if (!konumIzni()) {
            String[] l = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                    : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
            requestPermissions(l, 1);
            return;
        }
        if (!getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            sayfaya("takipOldu('gps')");
            return;
        }
        SharedPreferences t = TakipServis.ayar(this);
        if (t.getLong("id", 0) == 0) t.edit().putLong("id", System.currentTimeMillis()).commit();
        startForegroundService(new Intent(this, TakipServis.class));
        sayfaya("takipOldu('basladi')");
    }

    @Override
    public void onRequestPermissionsResult(int kod, String[] izin, int[] sonuc) {
        super.onRequestPermissionsResult(kod, izin, sonuc);
        if (kod != 1) return;
        if (konumIzni()) takipBasla();
        else sayfaya("takipOldu('izin')");
    }

    private void sayfaya(String js) {
        web.evaluateJavascript("window.takipOldu&&" + js, null);
    }

    /** Sistem takibi kapattıysa uygulama açılınca kaldığı yerden sürdürür. */
    @Override
    protected void onResume() {
        super.onResume();
        if (TakipServis.ayar(this).getLong("id", 0) != 0 && TakipServis.calisan == null && konumIzni()) {
            startForegroundService(new Intent(this, TakipServis.class));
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
                .setPositiveButton("İndir", (d, w) -> ac(new Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.APK))))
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
