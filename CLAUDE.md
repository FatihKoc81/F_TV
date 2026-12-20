# CLAUDE.md

> Depo haritası (hangi iş hangi depoda; F TV ≠ F-SPEED): https://github.com/FatihKoc81/APEX/blob/main/docs/DEPO-HARITASI.md

## DOĞRUDAN UYGULAMA (sahip kararı 2026-12-02, tüm depolar için kalıcı)

- Testlerden geçen her değişiklik doğrudan varsayılan dala (`main`) birleştirilir ve gönderilir.
- "Birleştireyim mi?", "main'e alayım mı?" gibi onay soruları sorulmaz; PR açılmaz (sahip ayrıca isterse açılır).
- Testler/derleme geçmezse birleştirilmez; hata düzeltilir, tekrar test edilir.

## İBRAHİM (sahip 2026-12-14)
- F TV'nin aynısı, ürün çeşidi `ibrahim` (`app/build.gradle.kts`): paket `com.iptvplayer.ibrahim`, ad "İBRAHİM", F TV ile yan yana kurulur.
- Ayrı hat (sahip 2026-12-14): İBRAHİM yalnız `ibrahim` dalından derlenir (sürüm `ibrahim-v1.0.N`, latest değil, `IBRAHIM.apk`);
  main yalnız F TV'yi (`v1.0.N`, `F-TV.apk`) yayınlar. F TV değişiklikleri İBRAHİM'e GİTMEZ; sahip özellikle "İBRAHİM'e de" derse
  main `ibrahim` dalına birleştirilir. Yalnız İBRAHİM'e özel değişiklik doğrudan `ibrahim` dalına yapılır.
- İBRAHİM'e özel: `app/src/ibrahim/.../Brand.kt` — Aksiyon sırasının ilk filmi yerine Eşref Tek dizisi (F TV'de `app/src/ftv` no-op).
  `Updater` İBRAHİM'de `BuildConfig.RELEASE_PREFIX` ("ibrahim-") ile sürüm listesinden kendi sürümünü seçer.
- Görev adları: `testFtvDebugUnitTest`, `assembleFtvRelease`, `assembleIbrahimRelease`. Metinlerde "F TV" yerine `BuildConfig.APP_NAME`.

## KALICI KURAL (sahip 2026-12-19) — F TV ve İBRAHİM
- Afişi (resmi) olmayan, yalnız yazıyla görünen film/dizi kartı hiçbir listede gösterilmez; afiş yüklenemezse de kart kaldırılır
  (`ui/NoPoster.kt`: `withPosters()`, `NoPoster.mark`). Canlı kanallar etkilenmez.
- Sıradaki seçili kart genişleyip geniş (kırpılmış) resme geçmez; afişin tamamı kalır (`ExpandRow`, `expanded = false`).

## Donma/çökme raporları (sahip 2026-12-19)
- `Reporter.kt` raporları Cloudflare Worker `ftv-rapor` (https://ftv-rapor.fatihkoc7.workers.dev/r) → KV `FTV_RAPORLAR`'a gönderir
  (60 gün saklanır). Yalnız uygulama, sürüm, saat, yığın; adresler ve uzun sayılar silinir. Ekranda "fotoğrafını gönder" penceresi yok.
  Raporları okumak: Cloudflare API ile KV `FTV_RAPORLAR` anahtarlarını listele.

## KALICI KURALLAR (sahip 2026-12-15: "Ne olursa olsun bunlar değişmesin") — F TV ve İBRAHİM
- Animasyon filmleri YALNIZ Animasyon sırasında ve Animasyon kategorisinde görünür; Aile, Komedi vb. hiçbir sırada görünmez.
  Kod: `MainViewModel.animationOnly` — `genreRows` sonunda ve `homeGenres` her atamada (kayıtlı ana sayfa dahil) çalışır.
- İBRAHİM'de Aksiyon sırasının ilk kartı her zaman Eşref Tek'dır (`app/src/ibrahim/.../Brand.kt` `pinRows`); `homeGenres`
  her atamada ve Kategoriler sayfasında uygulanır. Bu iki kural hiçbir değişiklikle kaldırılmaz/atlanmaz; main → ibrahim
  birleştirmelerinde de korunur.
