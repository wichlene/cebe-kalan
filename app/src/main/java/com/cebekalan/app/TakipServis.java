package com.cebekalan.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/** Vardiya açıkken rotayı bu cihazdaki bir dosyaya yazar. Dosya yedeğe girmez. */
public class TakipServis extends Service implements LocationListener {
    private static final String KANAL = "takip";
    static volatile TakipServis calisan;

    private long id;
    private volatile double metre;
    private volatile int nokta;
    private double enlem, boylam;
    private long zaman;
    private int atilan;
    private long sonBildirim;

    static SharedPreferences ayar(Context c) {
        return c.getSharedPreferences("takip", MODE_PRIVATE);
    }

    static File klasor(Context c) {
        File d = new File(c.getNoBackupFilesDir(), "izler");
        d.mkdirs();
        return d;
    }

    static File dosya(Context c, long id) {
        return new File(klasor(c), id + ".csv");
    }

    /** Dosyadaki noktaların toplam uzunluğu. */
    static double uzunluk(File f) {
        double m = 0;
        float[] r = new float[1];
        try (BufferedReader o = new BufferedReader(new FileReader(f))) {
            double a = 0, b = 0;
            boolean ilk = true;
            for (String s; (s = o.readLine()) != null; ) {
                String[] p = s.split(",");
                if (p.length != 3) continue;
                double x = Double.parseDouble(p[1]), y = Double.parseDouble(p[2]);
                if (!ilk) {
                    Location.distanceBetween(a, b, x, y, r);
                    m += r[0];
                }
                a = x;
                b = y;
                ilk = false;
            }
        } catch (IOException | NumberFormatException e) {
            Log.w("Takip", "Rota okunamadı", e);
        }
        return m;
    }

    double km() {
        return metre / 1000;
    }

    int nokta() {
        return nokta;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        id = ayar(this).getLong("id", 0);
        if (id == 0) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (calisan == this) return START_STICKY;
        try {
            kanal(this, KANAL, "Vardiya takibi", NotificationManager.IMPORTANCE_LOW);
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, bildirim(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(1, bildirim());
            }
            metre = uzunluk(dosya(this, id));
            getSystemService(LocationManager.class).requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 4000, 0, this, Looper.getMainLooper());
            calisan = this;
        } catch (RuntimeException e) {
            // Android arka planda izin vermedi. Uygulama yeniden açılınca kaldığı yerden sürer.
            Log.w("Takip", "Başlatılamadı", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onLocationChanged(Location l) {
        if (l.hasAccuracy() && l.getAccuracy() > 40) return;
        if (nokta > 0) {
            float[] r = new float[1];
            Location.distanceBetween(enlem, boylam, l.getLatitude(), l.getLongitude(), r);
            // Dururken oluşan küçük oynamalar km'ye yazılmaz.
            if (r[0] < Math.max(12, l.getAccuracy())) return;
            double sn = Math.max(1, (l.getTime() - zaman) / 1000.0);
            // Uydu sıçraması: birkaç kez üst üste gelmedikçe kabul edilmez.
            if (r[0] / sn > 50 && ++atilan < 4) return;
            metre += r[0];
        }
        atilan = 0;
        enlem = l.getLatitude();
        boylam = l.getLongitude();
        zaman = l.getTime();
        try (FileWriter y = new FileWriter(dosya(this, id), true)) {
            y.write(String.format(Locale.US, "%d,%.5f,%.5f\n", zaman, enlem, boylam));
            nokta++;
        } catch (IOException e) {
            Log.w("Takip", "Rota yazılamadı", e);
        }
        long simdi = System.currentTimeMillis();
        if (simdi - sonBildirim > 20_000) {
            sonBildirim = simdi;
            getSystemService(NotificationManager.class).notify(1, bildirim());
        }
    }

    // Android 10 ve öncesinde bu işlevlerin varsayılanı yok, tanımlanmazsa uygulama çöker.
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
    @Override public void onStatusChanged(String p, int d, Bundle b) { }

    static void kanal(Context c, String id, String ad, int onem) {
        c.getSystemService(NotificationManager.class)
                .createNotificationChannel(new NotificationChannel(id, ad, onem));
    }

    static PendingIntent ac(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification bildirim() {
        return new Notification.Builder(this, KANAL)
                .setSmallIcon(R.drawable.bildirim)
                .setContentTitle("Vardiya açık")
                .setContentText(String.format(new Locale("tr"), "%.1f km yol yaptın", km()))
                .setWhen(id)
                .setUsesChronometer(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(ac(this))
                .build();
    }

    @Override
    public void onDestroy() {
        getSystemService(LocationManager.class).removeUpdates(this);
        if (calisan == this) calisan = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
