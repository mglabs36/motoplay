# MotoPlay

Motosikletler için CarPlay tarzı Android sürüş paneli. Kotlin + Jetpack Compose. **Android 7.0 (API 24) ve üzeri.**

Geliştirici: **MGLabs by Mahsun**

## Kurulum
[Releases](../../releases) sayfasından en son `MotoPlay-v4.0.X.apk` dosyasını telefona indirip kur
("bilinmeyen kaynaklardan yükleme" iznini vermen gerekebilir).

## Özellikler
- **Panel:** üstte durum çubuğu (saat, kayıt, rota, hava, kulaklık, GPS, pil), CarPlay tarzı dock (sayfalar, çalan şarkı, sesli komut, uygulamalar)
- **Kartlar:** hız (analog / dijital / bar), yatış açısı, maks. yatış, G-kuvveti, tur zamanlayıcı, rota ve varış saati, Trip A/B,
  kilometre sayacı, müzik, harita, saat, hava durumu, gün ışığı, pil, sürüş süresi, mesafe, ortalama / maksimum hız,
  hız sınırı, pusula, rakım, 0-100, navigasyon kısayolları, park yeri, yakıt menzili, bakım, favori kişiler, sürüş kaydı, SOS
- **Düzenleme:** uzun bas → kartlar titrer; sürükle-bırak, boyutlandır, sil, kart ekle; sayfa ekle/sil/sırala;
  hazır düzenler (Şehir içi, Minimal, Tur, Pist) ve profiller
- **Temalar:** Sport, Gece Mavisi, Gündüz, Neon, Karbon, Retro; vurgu rengi; otomatik gece/gündüz; arka plan fotoğrafı; tema paylaşma
- **Sayfa geçişleri:** kayma, solma, 3D küp, yakınlaşma; kaydırma hassasiyeti
- **Navigasyon:** uygulama içi adım adım Türkçe sesli yol tarifi, rotadan çıkınca yeniden hesaplama, rota önizleme,
  gidilen rota ve mesafe otomatik kaydedilir; istenirse Google Haritalar / Waze; yakındaki benzinlik/şarj/otopark/servis/hastane/eczane
- **Güvenlik:** düşme algılama + geri sayım + acil kişilere konumlu SMS, SOS, periyodik konum SMS'i, mola hatırlatıcısı,
  hız sınırı / hız kamerası / kişisel hız alarmı / yağmur tahmini uyarıları (sesli)
- **Müzik ve iletişim:** Spotify / YouTube Music vb. kontrolü, gelen arama kartı, otomatik SMS yanıtı, SMS'i sesli okuma, Türkçe sesli komutlar
- **Kayıtlar:** otomatik sürüş kaydı, rota haritası, hız ve yatış grafikleri, GPX paylaşma, haftalık/aylık istatistik
- **Motor:** yakıt defteri (L/100 km, ₺/km, menzil), bakım hatırlatıcıları, km sayacı, motor profili
- **Bildirimler:** seçtiğin uygulamaların (WhatsApp, Telegram, SMS…) bildirimleri uygulama içinde, hızlı yanıt ve sesli okuma
- **Hava durumu:** saatlik ve 7 günlük tahmin, hissedilen sıcaklık, rüzgar/ani rüzgar, nem, UV, sürüş uygunluk puanı
- **Diğer:** yatayda otomatik yön kilidi, hızlı ayarlar paneli, güneş modu (tam parlaklık), HUD modu, tam yedekleme / geri yükleme, Bluetooth ile otomatik açılma

### v4 ile gelenler
- **Güvenlik:** gerçek SMS gönderim sonucu ve tekrar deneme, isteğe bağlı otomatik arama, kaza anı kaydı (60 sn), ekran kapalıyken düşme algılama
- **Yol:** yan rüzgar / buzlanma uyarısı, rota üstü hava, gidiş yönüne göre kamera uyarısı, çevrimdışı Türkiye haritası ve kamera listesi
- **Kayıt:** kapanma sonrası sürüş kurtarma, geçilen yollar haritası, sürüş karşılaştırma, birden fazla motor
- **Donanım:** yol kamerası, OBD (ELM327), akıllı saate yansıyan uyarılar, küçük pencere, hızlı ayar düğmesi
- **Bakım:** arka planda hatırlatma, otomatik yedek, güncelleme denetimi

## Derleme
GitHub Actions her push'ta APK derler; `main` dalını ve mesajında `[yayin]` geçen commit'leri Releases'e ekler; ayrıca örnek verilerle ekran görüntüleri çıkarıp `screenshots` dalına koyar.
Yerelde: `./gradlew assembleRelease` (yazı tipleri ilk derlemede Google Fonts deposundan indirilir).

Yayımlanan APK, depoda bulunmayan bir anahtarla imzalanır. Anahtar GitHub'da `ANDROID_SIGNING` adlı Actions secret'ında durur
(biçimi: `şifre.base64(PKCS12)`, takma ad `motoplay`). Secret yoksa derleme geçici anahtarla yapılır ve yayımlanmaz.
Anahtar kaybolursa yeni sürümler eskisinin üstüne kurulamaz; yedeğini güvenli bir yerde sakla.
