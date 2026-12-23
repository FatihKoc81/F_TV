# F TV'nin Google Play sürümü (com.fatihkoc.ftvplayer)

Mağaza dışı F TV'nin (`app/`) arayüzünü kullanan ayrı uygulama. İçerik ya da hazır kaynak sunmaz: yalnız kullanıcının eklediği HTTPS M3U,
seçtiği yerel M3U dosyası ve HTTPS Xtream hesabı. APK güncelleyici, hazır katalog, yetişkin bölümü, mikrofon ve dış rapor yoktur.

- Kod 2026-12-23'te main'e alındı. Öncesinde yalnız `verify/ftv-play-*` dallarında, iş akışına gömülü yamalar hâlindeydi (temel: 1.0.359).
- `app/` tarafında ana sayfa ya da gezinme değişirse `play/src/main/.../ui` altına da taşınır.
- Sürüm: `play/build.gradle.kts` (kod ve ad birlikte artar). Yeni AAB: `claude/ftv-play*` dalına gönder ya da "Play AAB" iş akışını elle çalıştır;
  derler, telefon ve Android TV öykünücüsünde dener, imzalar, `play-v1.0.N` sürümüne koyar. Play Console'a yükleme sahibindedir.
- `play/denetle.py` paketi denetler (kimlik, sürüm, yalnız HTTPS, izinler, hazır yayın yok).
