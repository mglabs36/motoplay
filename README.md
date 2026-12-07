# MotoPlay

Motosikletler için CarPlay tarzı Android sürüş paneli. Kotlin + Jetpack Compose.

## Kurulum
[Releases](../../releases) sayfasından en son `MotoPlay-v1.0.X.apk` dosyasını telefona indirip kur
("bilinmeyen kaynaklardan yükleme" iznini vermen gerekebilir).

## Özellikler
- **Panel:** kartlı (widget) sayfalar, sağa-sola kaydırma, CarPlay tarzı dock
- **Kartlar:** hız (analog / dijital / bar), yatış açısı, maks. yatış, müzik, harita, saat, hava durumu, pil,
  sürüş süresi, mesafe, ortalama / maksimum hız, hız sınırı, pusula, rakım, 0-100 ölçümü, navigasyon kısayolları,
  park yeri, yakıt menzili, bakım, favori kişiler, sürüş kaydı, SOS
- **Düzenleme:** uzun bas → kartlar titrer; sürükle-bırak, boyutlandır, sil, kart ekle; sayfa ekle/sil/sırala;
  hazır düzenler (Minimal, Tur, Pist); profiller (Şehir içi, Uzun yol…)
- **Temalar:** Sport, Karanlık, Aydınlık, Neon, Karbon, Retro; vurgu rengi; otomatik gece/gündüz;
  arka plan fotoğrafı; tema dışa/içe aktarma
- **Sayfa geçişleri:** kayma, solma, 3D küp, yakınlaşma; kaydırma hassasiyeti
- **Navigasyon:** OpenStreetMap haritası, adres arama, ev/iş/favoriler, yakındaki benzinlik/şarj/otopark/servis,
  Google Haritalar (motosiklet modu) veya Waze ile rota
- **Güvenlik:** düşme algılama + geri sayım + acil kişilere konumlu SMS, manuel SOS, periyodik konum SMS'i,
  mola hatırlatıcısı, hız sınırı ve hız kamerası uyarıları (sesli), yağış uyarısı
- **Müzik ve iletişim:** Spotify / YouTube Music vb. kontrolü, gelen arama kartı (aç/reddet),
  sürüşte otomatik SMS yanıtı, gelen SMS'i sesli okuma, Türkçe sesli komutlar
- **Kayıtlar:** otomatik sürüş kaydı, rota haritası, hız ve yatış grafikleri, GPX paylaşma, haftalık/aylık istatistik
- **Motor:** yakıt defteri (L/100km, ₺/km, menzil), bakım hatırlatıcıları, km sayacı, motor profili
- **HUD modu:** cama yansıtmak için aynalı büyük hız göstergesi
- **Bluetooth:** kask interkomuna bağlanınca MotoPlay'i açma

## Derleme
GitHub Actions her push'ta APK derler ve Releases'e ekler. Yerelde: `./gradlew assembleRelease`.

APK, repodaki herkese açık geliştirme anahtarıyla (`app/signing/debug.keystore`) imzalanır; böylece yeni sürümler
eskisinin üzerine kurulabilir. Play Store'a yüklemek için ayrı, gizli bir imza anahtarı gerekir.
