# F TV'nin Google Play sürümü (com.fatihkoc.ftvplayer)

Mağaza dışı F TV'nin (`app/`) arayüzünü kullanan ayrı uygulama. İçerik ya da hazır kaynak sunmaz: yalnız kullanıcının eklediği M3U adresi,
seçtiği yerel M3U dosyası ve Xtream hesabı. APK güncelleyici, hazır katalog, mikrofon ve dış rapor yoktur.

- Kod 2026-12-23'te main'e alındı. Öncesinde yalnız `verify/ftv-play-*` dallarında, iş akışına gömülü yamalar hâlindeydi (temel: 1.0.359).
- 1.0.372, normal F TV 1.0.367'nin (`v1.0.367`) aynısıdır: ana sayfa, menü, oynatıcı ve hesap kodu 3'lü birleştirmeyle alındı. Bilerek ayrı kalanlar: hazır katalog,
  dublaj, uygulama içi güncelleyici ve hata raporu yok; sesli arama mikrofon izni yerine sistemin arama ekranını kullanır.
  1.0.371 numarası `verify/ftv-play371-*` dallarındaki (yalnız HTTPS girişli) denemeye ait, kullanılmadı.
- `app/` tarafında ana sayfa ya da gezinme değişirse `play/src/main/.../ui` altına da taşınır.
- Sürüm: `play/build.gradle.kts` (kod ve ad birlikte artar). Yeni AAB: `claude/ftv-play*` dalına gönder ya da "Play AAB" iş akışını elle çalıştır;
  derler, telefon ve Android TV öykünücüsünde dener, imzalar, `play-v1.0.N` sürümüne koyar. Play Console'a yükleme sahibindedir.
- HTTP (sahip 2026-12-23: "Ben HTTP ile giriş yapmak istiyorum"): `http://` yazılınca giriş ekranında şifrelenmediği yazar ve düğme "HTTP ile giriş yap"
  olur; bu seçim hesaba kaydedilir. Protokolsüz adres http sayılır (1.0.367 gibi). `https://` hesaplar HTTPS'ten HTTP'ye düşürülmez. Google'ın kullanıcı verisi kuralı şifreli iletim ister,
  bu yüzden incelemede sorun çıkabilir; Veri güvenliği formunda "aktarımda şifreleniyor" denmez.
- `play/denetle.py` paketi denetler (kimlik, sürüm, izinler, hazır yayın yok).
- Ebeveyn denetimi (1.0.373): kullanıcının kendi listesindeki yetişkin kanallar gizlidir, yalnız belirlediği şifreyle açılır. 1.0.372'ye kadar şifre kaydı
  Play'de kapalıydı ve ekran her şifreye "yanlış" diyordu. Açılan kanallar ana sayfaya eklenmez. Google'ın cinsel içerik kuralı inceleme riski taşır.
- TV afişi ve üst menü logosu (1.0.374): `drawable-*/tv_launcher_banner.png` ve `logo_wide.png`, her yoğunluk için ayrı. Üst menüde logo grubu, Ara ve dört sekmenin arası tek değerden gelir (`NAV_GAP`); TV denemesi çizilen boşlukları ölçer.
- Son paket: 1.0.374 (2026-12-24), `play-v1.0.374`. Dokuz denemenin hepsi geçti (TV'de kumandayla şifre dahil).
