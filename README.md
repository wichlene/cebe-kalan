# Cebe Kalan

Moto kuryeler için günlük net kazanç uygulaması.

- **APK:** Releases sayfasındaki `cebe-kalan.apk`. Bir kez kurulur.
- **Güncelleme:** `main` dalına giden her değişiklik derlenir. `web/index.html` değişiklikleri kurulu test uygulamasına kendiliğinden iner.
- **Depo herkese açık olmalı.** Gizli depoda telefon güncellemeyi okuyamaz.
- **Android kodu değişirse** `app/build.gradle` içindeki `kabuk` ve `web/kabuk.txt` birlikte artırılır. Uygulama yeni APK'yı indirmeyi önerir.
- `app/test.keystore` yalnızca test APK'sı içindir ve gizli değildir. Play Store anahtarını depoya koyma. `PLAY_ANAHTAR` (base64), `ANAHTAR_ADI` ve `ANAHTAR_SIFRE` adlarıyla GitHub Secrets'a ekle, AAB otomatik üretilir.
- Play Store sürümünde uygulama içi güncelleme kapalıdır, güncellemeyi Play yapar.
