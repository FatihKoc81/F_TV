# F TV'nin Google Play sürümü (com.fatihkoc.ftvplayer)

Mağaza dışı F TV'nin (`app/`) arayüzünü kullanan ayrı uygulama. İçerik ya da hazır kaynak sunmaz: yalnız kullanıcının eklediği M3U adresi,
seçtiği yerel M3U dosyası ve Xtream hesabı. APK güncelleyici, hazır katalog, yetişkin bölümü, mikrofon ve dış rapor yoktur.

- Kod 2026-12-23'te main'e alındı. Öncesinde yalnız `verify/ftv-play-*` dallarında, iş akışına gömülü yamalar hâlindeydi (temel: 1.0.359).
- 1.0.370 arayüzü F TV Test 1.0.364'ten (`verify/ftv-test-364-layout`): 8 görünür, 20 numaralı film, sonda yarım genişlik Tümünü izle, kompakt üst menü.
- `app/` tarafında ana sayfa ya da gezinme değişirse `play/src/main/.../ui` altına da taşınır.
- Sürüm: `play/build.gradle.kts` (kod ve ad birlikte artar). Yeni AAB: `claude/ftv-play*` dalına gönder ya da "Play AAB" iş akışını elle çalıştır;
  derler, telefon ve Android TV öykünücüsünde dener, imzalar, `play-v1.0.N` sürümüne koyar. Play Console'a yükleme sahibindedir.
- HTTP (sahip 2026-12-23: "Ben HTTP ile giriş yapmak istiyorum"): `http://` yazılınca giriş ekranında şifrelenmediği yazar ve düğme "HTTP ile giriş yap"
  olur; bu seçim hesaba kaydedilir. `https://` hesaplar HTTPS'ten HTTP'ye düşürülmez. Google'ın kullanıcı verisi kuralı şifreli iletim ister,
  bu yüzden incelemede sorun çıkabilir; Veri güvenliği formunda "aktarımda şifreleniyor" denmez.
- `play/denetle.py` paketi denetler (kimlik, sürüm, izinler, hazır yayın yok).
- Son paket: 1.0.370 (2026-12-23), `play-v1.0.370`. Sahibin gerçek sunucusunda, telefonunda ve TV'sinde denenmedi; öykünücüde uydurma HTTP sunucusuyla geçti.
