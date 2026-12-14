# CLAUDE.md

## DOĞRUDAN UYGULAMA (sahip kararı 2026-12-02, tüm depolar için kalıcı)

- Testlerden geçen her değişiklik doğrudan varsayılan dala (`main`) birleştirilir ve gönderilir.
- "Birleştireyim mi?", "main'e alayım mı?" gibi onay soruları sorulmaz; PR açılmaz (sahip ayrıca isterse açılır).
- Testler/derleme geçmezse birleştirilmez; hata düzeltilir, tekrar test edilir.

## İBRAHİM (sahip 2026-12-14)
- F TV'nin aynısı, ürün çeşidi `ibrahim` (`app/build.gradle.kts`): paket `com.iptvplayer.ibrahim`, ad "İBRAHİM", F TV ile yan yana kurulur.
- Her derleme aynı sürümde `F-TV.apk` ve `IBRAHIM.apk` yayınlar; `Updater.parse` kendi APK'sını (`BuildConfig.APK_NAME`) seçer.
- Görev adları: `testFtvDebugUnitTest`, `assembleFtvRelease`, `assembleIbrahimRelease`. Metinlerde "F TV" yerine `BuildConfig.APP_NAME`.
