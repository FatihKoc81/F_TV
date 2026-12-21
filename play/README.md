# F TV · Play adayı

Bu ayrı bir Android telefon/TV mağaza adayıdır; mağazada yayımlanmadı. Play paket adı com.fatihkoc.ftvplayer. GitHub’dan dağıtılan F TV (com.iptvplayer.app) ve İBRAHİM (com.iptvplayer.ibrahim) değişmez. Play uygulaması GitHub APK’sının üzerine kurulmaz; iki F TV sürümü yan yana kurulabilir ve ayarları ayrıdır. Sürüm kodunu Play Console’daki kayıtla doğrula.

Aday yalnız kullanıcının girip izleme hakkına sahip olduğu HTTPS medya bağlantıları ve doğrudan HTTPS yayınları içeren basit M3U listelerini oynatır. Hazır katalog, haricî APK güncellemesi, üçüncü taraf platform kataloğu, kilitli içerik, reklam, analitik veya medya sunucusu yoktur. Xtream hesabı, mevcut GitHub sürümüyle özellik eşitliği, eski ayarların aktarımı veya içerik lisansının doğrulanması bu aday kapsamında değil. Bir URL’yi açınca kullanıcının cihazı o URL’nin sağlayıcısına bağlanır.

Derle: ./gradlew -p play bundleRelease. Yerel varsayılan imzasızdır ve kurulum/yükleme için değildir. Gerçek Play yüklemesinde Play Console’un kayıtlı yükleme anahtarını kullan: FTV_PLAY_UPLOAD_KEYSTORE, FTV_PLAY_UPLOAD_STORE_PASSWORD, FTV_PLAY_UPLOAD_KEY_ALIAS, FTV_PLAY_UPLOAD_KEY_PASSWORD ile -PrequirePlaySigning=true. Yeni bir anahtar seçmeden önce ayrı Play paketinin mevcut kaydı ve anahtar devamlılığını kontrol et; GitHub APK’sının anahtarı değişmez; bu aday imzalama anahtarı oluşturmaz veya paylaşmaz.

Yayın öncesi: telefon ve TV kumandasıyla gerçek cihazda test; Play Console’da izin/veri güvenliği beyanları, gizlilik politikası, derecelendirme, yayın hakkı olan örneklerle TV ekran görüntüleri ve gerekirse inceleme talimatları; Play’in 16 KB ve Android TV kontrollerini çalıştır; doğru kapalı test veya üretim kanalını doğrula. Dosya Play Console’a gönderilmemiştir.
