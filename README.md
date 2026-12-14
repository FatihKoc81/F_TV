# IPTV Player

Android telefon ve Android TV'de çalışan, M3U listesi destekli basit IPTV oynatıcı.

## Özellikler
- M3U / M3U8 liste ekleme: **adres (URL)** ile veya **cihazdaki dosyadan**
- Kategoriler (`group-title`), kanal logoları (`tvg-logo`), arama
- Favoriler (kanala uzun basın)
- HLS (.m3u8), MPEG-TS, DASH ve normal video yayınları (ExoPlayer / Media3)
- Kanal başına `User-Agent` / `Referer` desteği (`#EXTVLCOPT` ve `adres|User-Agent=...`)
- Android TV: kumanda ile tam kullanım, TV ana ekranında görünür
- İzlerken kanal değiştirme: kumandada **YUKARI/AŞAĞI** veya **CH+/CH−**, telefonda **yukarı/aşağı kaydırma**

## APK'yı indirme
Her `main` dalına gönderimde GitHub Actions APK'yı otomatik derler:
**Releases → en son sürüm → `IPTV-Player.apk`**. Telefonda indirip açın
(bilinmeyen kaynaklardan kuruluma izin vermeniz istenir).

Android TV'ye kurmak için: APK'yı USB bellekle aktarın veya TV'ye "Downloader" uygulamasını kurup
release sayfasındaki APK bağlantısını girin.

## M3U nedir, nereden bulunur?
M3U, kanal adlarını ve yayın adreslerini alt alta yazan bir metin dosyasıdır:

```
#EXTM3U
#EXTINF:-1 tvg-logo="https://.../logo.png" group-title="Haber",Kanal Adı
https://yayin-adresi/playlist.m3u8
```

Ücretsiz ve yasal kaynak: [iptv-org/iptv](https://github.com/iptv-org/iptv) (dünyadaki açık yayınlar)
- Türkiye: `https://iptv-org.github.io/iptv/countries/tr.m3u`
- Tüm kanallar: `https://iptv-org.github.io/iptv/index.m3u`

## Ücretsiz platform filmleri (yasal)
Ana sayfadaki "Ücretsiz platformlarda…" sıraları, Türkiye'de **yasal olarak ücretsiz** (reklamlı ya da reklamsız)
izlenebilen ~2.500 filmdir (1980 ve sonrası; 1980 öncesi yapımlar uygulamada yok). Veri TMDB'nin "nerede izlenir" bilgisinden (JustWatch) gelir;
filme dokununca film, yayın hakkı olan platformda (JustWatch TV, Filmzie, Artiflix, FOUND TV, Cultpix…) açılır.
Uygulama film dosyası barındırmaz.

## Film paketleri ve güncellemeler (GitHub)
- Uygulama güncellemeleri: `main`'e her gönderimde GitHub Actions APK'yı derler ve `v1.0.N` sürümü olarak yayınlar;
  uygulama bu sürümleri kendisi denetler ve kurar.
- Film paketleri depoda **`paketler/`** klasöründe durur (`free.json.gz`, `free-tv.json.gz`, `youtube.json`, `tmdb.json.gz`);
  uygulama günde bir kez raw.githubusercontent.com'dan indirir. Yenilemek:
  `python3 tools/build-free-pack.py paketler/free.json.gz` (filmler), `python3 tools/build-free-pack.py paketler/free-tv.json.gz --tv`
  (diziler) ya da diğer betikler; sonra commit + push.

## Kendin derlemek
```
./gradlew assembleFtvRelease assembleIbrahimRelease
```
APK: `app/build/outputs/apk/ftv/release/` (F TV), `app/build/outputs/apk/ibrahim/release/` (İBRAHİM)

## Release imzalama (GitHub Secrets)
Release APK'sı için GitHub deposunda **Settings → Secrets and variables → Actions** bölümüne şu dört secret eklenir:

- `RELEASE_KEYSTORE_BASE64`: JKS dosyasının Base64 metninin tamamı
- `RELEASE_STORE_PASSWORD`: keystore parolası
- `RELEASE_KEY_ALIAS`: `iptvplayer`
- `RELEASE_KEY_PASSWORD`: anahtar parolası

Actions iş akışı JKS dosyasını yalnızca derleme sırasında geçici olarak oluşturur; anahtar ve parolalar depoya yazılmaz.
Eski depodaki imzalama anahtarı herkese açık kaldığı için güvenli kabul edilmemelidir. Yeni anahtarla imzalanan ilk APK,
eski imzalı uygulamanın üzerine doğrudan kurulamayabilir; bir kez eski uygulamayı kaldırıp yenisini kurmanız gerekebilir.
JKS dosyasını ve parolalarını güvenli bir yerde yedekleyin.

## 🎙️ Kendi sesinle dublaj (F-STUDIO)
Film ve dizileri **kendi klonlanmış sesinle Türkçe** izleyebilirsin. Ağır işi (yazıya dökme, çeviri, ses klonlama)
senin **ücretsiz Kaggle hesabının GPU'su** yapar (haftada ~30 saat); uygulama sunucuyu gerektiğinde kendisi açar.

1. kaggle.com'da hesap aç, telefonla doğrula. Profil → Settings → API → **Create New Token**.
2. Uygulama → ⚙ Ayarlar → Dublaj ve Ses → Kaggle kullanıcı adı + API anahtarı → "Sunucuyu aç ve sesleri getir".
   İlk açılış 10-15 dk sürer (paketler ve modeller kurulur); sunucu 20 dk kullanılmayınca kendiliğinden kapanır.
3. **Ses Stüdyosu**'nda profil oluştur; 2-3 tane 15-30 sn kayıt yap ya da "📁 Telefondan ses dosyası ekle".
   Kayıtlar telefonda da saklanır; sunucu her açılışta boş başladığı için uygulama onları kendisi yeniden yükler.
4. Bir filme **uzun bas → Dublajlı izle**. Sunucu kapalıysa açılmasını bekler.

Nasıl çalışır: video 60 sn'lik parçalara ayrılır. Her parçada konuşmalar Whisper ile yazıya dökülür,
NLLB-200 ile Türkçeye çevrilir, Chatterbox ile senin sesinle okunur; orijinal müzik/efektler kısık sesle altta kalır.

- Uygulama Kaggle'da özel `fstudio-iptv` not defteri açar; not defteri bu depoyu indirip `server/kaggle_kernel.py`'ı çalıştırır.
- Sunucunun her seferinde değişen adresi, eşleşme kodu üzerinden ntfy.sh ile bulunur (yalnızca adres paylaşılır, şifre değil).
- Yalnızca süresi belli videolarda çalışır (film/dizi); canlı kanallarda çalışmaz.
- Colab hâlâ kullanılabilir: `server/F-STUDIO-IPTV.ipynb` + ayarlarda "Colab / elle bağlantı".
- **ElevenLabs (isteğe bağlı):** ⚙ Ayarlar → Dublaj ve Ses → "ElevenLabs API anahtarı". Girilirse sesin ElevenLabs'te
  bir kez klonlanır ve dublaj onunla okunur; kota dolunca ücretsiz Chatterbox devam eder. Colab'da: `ELEVENLABS_API_KEY`.
- Sunucu kodu `server/` klasöründe; testler `cd server && python -m unittest test_server`;
  değiştirince `python server/build_notebook.py` ile not defterini yeniden üret.
- DublajTR (APEX) "Benim sesim" de aynı sunucunun `POST /api/tts` ucunu kullanır.
