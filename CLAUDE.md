# CLAUDE.md

## DOĞRUDAN UYGULAMA (sahip kararı 2026-12-02, tüm depolar için kalıcı)

- Testlerden geçen her değişiklik doğrudan varsayılan dala (`main`) birleştirilir ve gönderilir.
- "Birleştireyim mi?", "main'e alayım mı?" gibi onay soruları sorulmaz; PR açılmaz (sahip ayrıca isterse açılır).
- Testler/derleme geçmezse birleştirilmez; hata düzeltilir, tekrar test edilir.

## İBRAHİM (sahip 2026-12-14)
- F TV'nin aynısı, ürün çeşidi `ibrahim` (`app/build.gradle.kts`): paket `com.iptvplayer.ibrahim`, ad "İBRAHİM", F TV ile yan yana kurulur.
- Ayrı hat (sahip 2026-12-14): İBRAHİM yalnız `ibrahim` dalından derlenir (sürüm `ibrahim-v1.0.N`, latest değil, `IBRAHIM.apk`);
  main yalnız F TV'yi (`v1.0.N`, `F-TV.apk`) yayınlar. F TV değişiklikleri İBRAHİM'e GİTMEZ; sahip özellikle "İBRAHİM'e de" derse
  main `ibrahim` dalına birleştirilir. Yalnız İBRAHİM'e özel değişiklik doğrudan `ibrahim` dalına yapılır.
- İBRAHİM'e özel: `app/src/ibrahim/.../Brand.kt` — Aksiyon sırasının ilk filmi yerine Eşref Rüya dizisi (F TV'de `app/src/ftv` no-op).
  `Updater` İBRAHİM'de `BuildConfig.RELEASE_PREFIX` ("ibrahim-") ile sürüm listesinden kendi sürümünü seçer.
- Görev adları: `testFtvDebugUnitTest`, `assembleFtvRelease`, `assembleIbrahimRelease`. Metinlerde "F TV" yerine `BuildConfig.APP_NAME`.
