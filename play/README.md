# F TV Play kapalı test adayı 1.0.353

Orijinal F TV Android Compose ana ekranı, gezinme, ön gösterim, TOP 1000 ölçüleri, listeler, kategoriler, yerel arama, Media3 oynatıcı ve favoriler/izleme konumu geri dönüyor. Hiç liste eklenmemişken aynı yerleşimde boş kartlar gösterilir. Uygulama içerik veya hazır kaynak sunmaz. Sadece kullanıcının eklediği yetkili HTTPS M3U, seçtiği yerel M3U dokümanı ve HTTPS Xtream hesabı kullanılır. Liste, hesap bağlantısı, favoriler ve oynatma konumu cihazda tutulur; yedekleme kapalıdır. Dokunmatik ve kumanda ile gezinme mevcut orijinal arayüzü kullanır.

Play paketi com.fatihkoc.ftvplayer, minSdk 24, targetSdk 36. Mağaza dışı APK ve paketleri değişmez. APK yükleyici/güncelleyici, otomatik hazır kataloglar, yetişkin bölümünü açma, mikrofon erişimi, harici hata/donma raporu ve reklam yok. Gizlilik Politikası Ayarlar ve logo menüsünde bulunur.

`bash ./gradlew -p play bundleRelease` varsayılan imzasız AAB üretir. Aynı Play yükleme anahtarı dışarıdan güvenli sağlanmadıkça Play'e gönderilemez.
