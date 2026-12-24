# F TV'nin Google Play sürümü (com.fatihkoc.ftvplayer)

Mağaza dışı F TV'nin (`app/`) arayüzünü kullanan ayrı uygulama. İçerik ya da hazır kaynak sunmaz: yalnız kullanıcının eklediği M3U adresi,
seçtiği yerel M3U dosyası ve Xtream hesabı. APK güncelleyici, hazır katalog, yetişkin bölümü, mikrofon ve dış rapor yoktur.

- Kod 2026-12-23'te main'e alındı. Öncesinde yalnız `verify/ftv-play-*` dallarında, iş akışına gömülü yamalar hâlindeydi (temel: 1.0.359).
- 1.0.370 arayüzü F TV Test 1.0.364'ten (`verify/ftv-test-364-layout`): 8 görünür, 20 numaralı film, sonda yarım genişlik Tümünü izle, kompakt üst menü.
- `app/` tarafında ana sayfa ya da gezinme değişirse `play/src/main/.../ui` altına da taşınır.
- Sürüm: `play/build.gradle.kts` (kod ve ad birlikte artar). Yeni AAB: `claude/ftv-play*` dalına gönder ya da "Play AAB" iş akışını elle çalıştır;
  derler, telefon ve Android TV öykünücüsünde dener, imzalar, `play-v1.0.N` sürümüne koyar. Play Console'a yükleme sahibindedir.
- 1.0.371: TV arayüzü normal F TV 367 ile eşlendi; kategori önizlemeleri 16, başlık kumanda geçişi, ana sayfa 20 ve TOP/1000/FİLM etiketi, 8×3 film kataloğu ve devam etme listesi düzeltmeleri.
- HTTP: yalnız kullanıcı bilgisi, sorgu/erişim anahtarı ve özel başlık içermeyen herkese açık M3U/yayınlar. Xtream kullanıcı adı/şifre, özel yayın adresleri ve HTTPS oturumları yalnız HTTPS; HTTP eski hesap bilgileri gönderilmez, sağlayıcıdan güvenli adres istenir. HTTP public veri şifrelenmez; Veri güvenliği beyanı gerçek işleme göre hazırlanmalıdır. Güvenli bağlantıdan HTTP'ye yönlendirme, kimlikli başka sunucuya yönlendirme ve erişim reddinde kimlik değiştirme/yeniden deneme yoktur.
- `play/denetle.py` paketi denetler (kimlik, sürüm, izinler, hazır yayın yok).
