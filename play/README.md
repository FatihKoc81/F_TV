# F TV · Play adayı

Bu indirilemez mağaza sürümü değil, ayrı bir Android telefon/TV geliştirme adayıdır. Asıl F TV/İBRAHİM ve GitHub APK süreci değişmez. Paket adı com.iptvplayer.app korunur; sürüm kodunu Play Console’daki son sürüme göre doğrula.

Aday yalnız kullanıcının girip izleme hakkına sahip olduğu HTTPS medya bağlantıları ve doğrudan HTTPS yayınları içeren basit M3U listelerini oynatır. Hazır katalog, haricî APK güncellemesi, üçüncü taraf platform kataloğu, kilitli içerik, reklam, analitik veya medya sunucusu yoktur. Xtream hesabı, mevcut GitHub sürümüyle özellik eşitliği, eski ayarların aktarımı veya içerik lisansının doğrulanması bu aday kapsamında değil. Bir URL’yi açınca kullanıcının cihazı o URL’nin sağlayıcısına bağlanır.

Derle: ./gradlew -p play bundleRelease. Yerel varsayılan imzasızdır ve kurulum/yükleme için değildir. Gerçek Play yüklemesinde Play Console’un kayıtlı yükleme anahtarını kullan: FTV_PLAY_UPLOAD_KEYSTORE, FTV_PLAY_UPLOAD_STORE_PASSWORD, FTV_PLAY_UPLOAD_KEY_ALIAS, FTV_PLAY_UPLOAD_KEY_PASSWORD ile -PrequirePlaySigning=true. Yeni anahtar seçilmeden önce mevcut Play kaydını, anahtar devamlılığını ve GitHub kurulumunun güncellenebilirliğini kontrol et; bu aday imzalama anahtarı oluşturmaz veya paylaşmaz.

Yayın öncesi: telefon ve TV kumandasıyla gerçek cihazda test; Play Console’da izin/veri güvenliği beyanları, gizlilik politikası, derecelendirme, yayın hakkı olan örneklerle TV ekran görüntüleri ve gerekirse inceleme talimatları; Play’in 16 KB ve Android TV kontrollerini çalıştır; doğru kapalı test veya üretim kanalını doğrula. Dosya Play Console’a gönderilmemiştir.
